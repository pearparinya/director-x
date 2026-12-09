package com.pearparinya.automovie

import org.json.JSONObject

/** Shared validation for provider responses, persisted prompts, audit and resume. */
internal object ImagePromptValidation {
    private val banned = listOf("wardrobe", "outfit", "shoe", "master id", "reference image", "additional person")

    fun validEnhancement(value: String): Boolean =
        value.trim().length in 25..700 && banned.none { value.contains(it, ignoreCase = true) }

    fun validRecord(record: JSONObject?, sourceHash: String, taskId: String): Boolean =
        record != null && record.optString("source_sha256") == sourceHash &&
            validEnhancement(record.optString("enhancement")) &&
            (!record.has("task_id") || record.optString("task_id") == taskId)
}
