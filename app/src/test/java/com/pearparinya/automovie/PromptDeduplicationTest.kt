package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class PromptDeduplicationTest {
    @Test fun preservesDistinctRulesAndReducesUtf8Bytes() {
        val original="รักษา MASTER\nKeep exact dialogue\nรักษา MASTER\nKeep exact dialogue\nKeep exact dialogue order"
        val compact=deduplicatePromptLines(original)
        assertEquals("รักษา MASTER\nKeep exact dialogue\nKeep exact dialogue order",compact)
        assertTrue(compact.toByteArray(Charsets.UTF_8).size < original.toByteArray(Charsets.UTF_8).size)
        assertEquals(compact,deduplicatePromptLines(compact))
    }
}
