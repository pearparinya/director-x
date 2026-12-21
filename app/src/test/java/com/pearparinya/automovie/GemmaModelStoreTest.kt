package com.pearparinya.automovie

import com.pearparinya.automovie.localai.GemmaModelStore
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.CancellationException

class GemmaModelStoreTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun absentOrBadModelCannotEnable() {
        val store = GemmaModelStore(temporary.root)
        assertFalse(store.enabled())
        assertTrue(runCatching { store.enable() }.isFailure)
        store.model.parentFile!!.mkdirs()
        store.model.writeText("corrupt")
        assertTrue(runCatching { store.enable() }.isFailure)
        assertFalse(store.enabled())
        assertEquals("corrupt", store.model.readText())
    }

    @Test fun wrongImportPreservesOriginalAndNeverEnables() {
        val store = GemmaModelStore(temporary.root)
        store.model.parentFile!!.mkdirs()
        store.model.writeText("prior bytes")
        val original = store.model.readBytes()
        val failure = runCatching {
            store.importModel(ByteArrayInputStream("wrong hash".toByteArray()))
        }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertArrayEquals(original, store.model.readBytes())
        assertFalse(store.enabled())
        assertFalse(store.model.parentFile!!.listFiles().orEmpty().any { it.name.endsWith(".part") })
    }

    @Test fun cancelledImportAndDisableDoNotDeleteModel() {
        val store = GemmaModelStore(temporary.root)
        store.model.parentFile!!.mkdirs()
        store.model.writeText("prior")
        val marker = File(store.model.parentFile, "enable-story-shadow")
        assertTrue(marker.createNewFile())
        assertTrue(store.enabled())
        val failure = runCatching {
            store.importModel(ByteArrayInputStream("wrong".toByteArray())) { true }
        }.exceptionOrNull()
        assertTrue(failure is CancellationException)
        assertEquals("prior", store.model.readText())
        assertTrue(store.enabled())
        store.disable()
        assertFalse(store.enabled())
        assertEquals("prior", store.model.readText())
    }
}
