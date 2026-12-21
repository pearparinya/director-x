package com.pearparinya.automovie

import com.pearparinya.automovie.localai.GemmaModelStore
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.CancellationException
import java.net.HttpURLConnection
import java.net.URL
import java.io.InputStream
import com.pearparinya.automovie.localai.GemmaModelDownload
import com.pearparinya.automovie.localai.GemmaStoryShadow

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

    @Test fun reportedLengthAndDigestFailuresAreDistinct() {
        fun reason(action: () -> Unit) =
            (runCatching { action() }.exceptionOrNull() as GemmaModelStore.ImportFailure).kind
        assertEquals(GemmaModelStore.ImportError.SIZE, reason { GemmaModelStore.validateReportedSize(123) })
        GemmaModelStore.validateReportedSize(null)
        GemmaModelStore.validateReportedSize(GemmaModelStore.MODEL_BYTES)
        assertEquals(GemmaModelStore.ImportError.HASH, reason {
            GemmaModelStore.validateModel(GemmaModelStore.MODEL_BYTES, "wrong")
        })
        GemmaModelStore.validateModel(GemmaModelStore.MODEL_BYTES, GemmaStoryShadow.MODEL_SHA256)
    }

    @Test fun incompleteStreamReportsActualBytesAndKeepsOriginal() {
        val store = GemmaModelStore(temporary.root)
        store.model.parentFile!!.mkdirs()
        store.model.writeText("original")
        val abandoned = File(store.model.parentFile, "gemma-abandoned.part").apply { writeText("staging") }
        val unrelated = File(store.model.parentFile, "unrelated.part").apply { writeText("keep") }
        val events = mutableListOf<GemmaModelStore.Progress>()
        val error = runCatching {
            store.importModel(ByteArrayInputStream(ByteArray(4096)), progress = { events.add(it) })
        }.exceptionOrNull() as GemmaModelStore.ImportFailure
        assertEquals(GemmaModelStore.ImportError.SIZE, error.kind)
        assertEquals(GemmaModelStore.Phase.CHECKING, events.first().phase)
        assertEquals(4096L, events.last().bytes)
        assertEquals(GemmaModelStore.Phase.VERIFYING, events.last().phase)
        assertTrue(events.zipWithNext().all { (a,b) -> a.bytes <= b.bytes })
        assertEquals("original", store.model.readText())
        assertFalse(abandoned.exists())
        assertEquals("keep", unrelated.readText())
        assertFalse(store.enabled())
    }

    @Test fun cancellationAfterSomeBytesPreservesOriginalAndRemovesStaging() {
        val store = GemmaModelStore(temporary.root)
        store.model.parentFile!!.mkdirs()
        store.model.writeText("original")
        var cancelled = false
        val failure = runCatching {
            store.importModel(ByteArrayInputStream(ByteArray(2 * 1024 * 1024)),
                progress = { if (it.bytes > 0) cancelled = true }, cancelled = { cancelled })
        }.exceptionOrNull()
        assertTrue(failure is CancellationException)
        assertEquals("original", store.model.readText())
        assertFalse(store.model.parentFile!!.listFiles().orEmpty().any { it.name.startsWith("gemma-") && it.name.endsWith(".part") })
    }

    private class FakeConnection(url: URL, private val status: Int, private val headers: Map<String,String>) : HttpURLConnection(url) {
        var disconnected = false
        var openedBody = false
        override fun connect() {}
        override fun disconnect() { disconnected = true }
        override fun usingProxy() = false
        override fun getResponseCode() = status
        override fun getHeaderField(name: String?) = name?.let { headers[it] }
        override fun getInputStream(): InputStream {
            openedBody = true
            return ByteArrayInputStream(byteArrayOf(1))
        }
    }

    @Test fun downloadRejectsUntrustedRedirectAndDoesNotRetryHttpFailure() {
        val store = GemmaModelStore(temporary.root)
        val connections = mutableListOf<FakeConnection>()
        val redirect = runCatching {
            GemmaModelDownload.download(store, {}, { false }) { url ->
                FakeConnection(url, 302, mapOf("Location" to "http://hf.co/wrong")).also { connections.add(it) }
            }
        }.exceptionOrNull() as GemmaModelStore.ImportFailure
        assertEquals(GemmaModelStore.ImportError.SOURCE, redirect.kind)
        assertEquals(1, connections.size)
        assertTrue(connections.single().disconnected)
        connections.clear()
        val http = runCatching {
            GemmaModelDownload.download(store, {}, { false }) { url ->
                FakeConnection(url, 503, emptyMap()).also { connections.add(it) }
            }
        }.exceptionOrNull() as GemmaModelStore.ImportFailure
        assertEquals(GemmaModelStore.ImportError.HTTP, http.kind)
        assertEquals(1, connections.size)
        assertFalse(connections.single().openedBody)
    }

    @Test fun trustedCdnRedirectChecksLengthBeforeOpeningBody() {
        val store = GemmaModelStore(temporary.root)
        val connections = mutableListOf<FakeConnection>()
        val failure = runCatching {
            GemmaModelDownload.download(store, {}, { false }) { url ->
                (if (connections.isEmpty()) FakeConnection(url, 302, mapOf("Location" to "https://cas-bridge.xethub.hf.co/model"))
                else FakeConnection(url, 200, mapOf("Content-Length" to "123"))).also { connections.add(it) }
            }
        }.exceptionOrNull() as GemmaModelStore.ImportFailure
        assertEquals(GemmaModelStore.ImportError.SIZE, failure.kind)
        assertEquals(2, connections.size)
        assertTrue(connections.all { it.disconnected && !it.openedBody })
        assertFalse(store.hasModel())
    }
}
