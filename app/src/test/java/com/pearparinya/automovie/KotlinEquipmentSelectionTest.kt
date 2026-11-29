package com.pearparinya.automovie

import org.junit.Assert.*
import org.junit.Test

class KotlinEquipmentSelectionTest {
    @Test fun explicitCatalogMatchesNeverInventOwners() {
        val catalog = listOf("P1" to "ดาบเงา", "P2" to "โล่", "P3" to "")
        val before = StoryHttpAttempts.total()
        assertEquals(mapOf("P1" to ""), KotlinEquipmentSelection.propose("พบดาบเงา", catalog))
        assertTrue(KotlinEquipmentSelection.propose("ไม่มีอุปกรณ์", catalog).isEmpty())
        assertEquals(before, StoryHttpAttempts.total())
    }
    @Test fun rejectsUnknownEquipmentAndOwners() {
        assertTrue(KotlinEquipmentSelection.validate(mapOf("P1" to "A1"), setOf("P1"), setOf("A1")))
        assertTrue(KotlinEquipmentSelection.validate(mapOf("P1" to ""), setOf("P1"), emptySet()))
        assertFalse(KotlinEquipmentSelection.validate(mapOf("P2" to "A1"), setOf("P1"), setOf("A1")))
        assertFalse(KotlinEquipmentSelection.validate(mapOf("P1" to "A2"), setOf("P1"), setOf("A1")))
    }
    @Test fun confirmationRejectsRemovedMasterOrActorWithoutChangingApprovedSelection() {
        val approved = mapOf("P1" to "A1")
        val draft = approved + ("P2" to "A2")
        assertFalse(KotlinEquipmentSelection.validate(draft, setOf("P1"), setOf("A1","A2")))
        assertFalse(KotlinEquipmentSelection.validate(draft, setOf("P1","P2"), setOf("A1")))
        assertEquals(mapOf("P1" to "A1"), approved)
        assertTrue(KotlinEquipmentSelection.validate(draft, setOf("P1","P2"), setOf("A1","A2")))
    }
    @Test fun automaticSelectionPreservesConfirmedOwnersAndNeverCallsProvider() {
        val catalog = listOf("P1" to "ดาบเงา", "P2" to "โล่", "P3" to "คทา")
        val confirmed = mapOf("P1" to "A1", "P3" to "A2")
        val before = StoryHttpAttempts.total()
        assertEquals(mapOf("P1" to "A1", "P2" to "", "P3" to "A2"),
            KotlinEquipmentSelection.automaticSelection("ดาบเงา โล่", catalog, confirmed, setOf("A1", "A2")))
        assertNull(KotlinEquipmentSelection.automaticSelection("โล่", catalog.dropLast(1), confirmed, setOf("A1", "A2")))
        assertNull(KotlinEquipmentSelection.automaticSelection("โล่", catalog, confirmed, setOf("A1")))
        assertEquals(mapOf("P1" to "A1", "P3" to "A2"), confirmed)
        assertEquals(emptyMap<String, String>(), KotlinEquipmentSelection.automaticSelection("ไม่มีอุปกรณ์", catalog, emptyMap(), emptySet()))
        assertEquals(before, StoryHttpAttempts.total())
    }
    @Test fun counterTracksConcurrentAttemptsByProvider() {
        val key = "test-" + java.util.UUID.randomUUID()
        val threads = List(4) { Thread { repeat(100) { StoryHttpAttempts.record(key) } } }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        assertEquals(400L, StoryHttpAttempts.count(key))
    }
}
