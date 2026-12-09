package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ImagePromptValidationTest {
    private val hash = "source-hash"
    private val task = "EP01_SC01"
    private val note = "Use a steady medium camera angle with soft lighting."
    private fun record(value: String = note) = JSONObject()
        .put("source_sha256", hash).put("task_id", task).put("enhancement", value)

    @Test fun validProviderAndRecordAgree() {
        assertTrue(ImagePromptValidation.validEnhancement(note))
        assertTrue(ImagePromptValidation.validRecord(record(), hash, task))
    }

    @Test fun lengthBoundariesAndWhitespaceAgree() {
        for (length in listOf(0, 24, 25, 700, 701)) {
            val value = "  " + "a".repeat(length) + "  "
            val expected = length in 25..700
            assertEquals(expected, ImagePromptValidation.validEnhancement(value))
            assertEquals(expected, ImagePromptValidation.validRecord(record(value), hash, task))
        }
    }

    @Test fun forbiddenTermsAreCaseInsensitiveAtBothBoundaries() {
        for (term in listOf("WARDROBE", "Outfit", "SHOE", "Master ID", "REFERENCE IMAGE", "Additional Person")) {
            val value = "$note $term"
            assertFalse(ImagePromptValidation.validEnhancement(value))
            assertFalse(ImagePromptValidation.validRecord(record(value), hash, task))
        }
    }

    @Test fun staleSourceAndWrongTaskAreRejected() {
        assertFalse(ImagePromptValidation.validRecord(record(), "changed", task))
        assertFalse(ImagePromptValidation.validRecord(record(), hash, "EP02_SC01"))
        assertFalse(ImagePromptValidation.validRecord(record().put("task_id", ""), hash, task))
    }

    @Test fun legacyRecordRemainsReadableButStillValidated() {
        val legacy = record().apply { remove("task_id") }
        assertTrue(ImagePromptValidation.validRecord(legacy, hash, task))
        assertFalse(ImagePromptValidation.validRecord(legacy, "changed", task))
        assertFalse(ImagePromptValidation.validRecord(legacy.put("enhancement", "short"), hash, task))
    }

    @Test fun absentOrMalformedRecordCannotBeVerified() {
        assertFalse(ImagePromptValidation.validRecord(null, hash, task))
        assertFalse(ImagePromptValidation.validRecord(JSONObject(), hash, task))
        val malformed = runCatching { JSONObject("not json") }.getOrNull()
        assertFalse(ImagePromptValidation.validRecord(malformed, hash, task))
    }

    @Test fun missingProviderEnhancementCannotBeVerified() {
        assertFalse(ImagePromptValidation.validEnhancement(""))
        assertFalse(ImagePromptValidation.validRecord(record().apply { remove("enhancement") }, hash, task))
    }

    @Test fun nonStringEnhancementCannotBecomePromptByCoercion() {
        val invalidValues = listOf(JSONObject().put("camera", note),
            org.json.JSONArray().put(note), JSONObject.NULL, 123456789)
        for (value in invalidValues) {
            val invalid = record().put("enhancement", value)
            assertEquals("", ImagePromptValidation.enhancement(invalid))
            assertFalse(ImagePromptValidation.validRecord(invalid, hash, task))
        }
        assertEquals(note, ImagePromptValidation.enhancement(record("  $note  ")))
    }

    @Test fun nonStringIdentityCannotMatchByCoercion() {
        assertFalse(ImagePromptValidation.validRecord(record().put("task_id", 123), hash, "123"))
        assertFalse(ImagePromptValidation.validRecord(record().put("source_sha256", 123), "123", task))
    }
}
