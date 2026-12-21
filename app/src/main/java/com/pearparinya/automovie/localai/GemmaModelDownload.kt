package com.pearparinya.automovie.localai

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CancellationException

/** Public, SHA-pinned model download. No keys, paid AI requests, or automatic retries. */
internal object GemmaModelDownload {
    private val redirectCodes = setOf(301, 302, 303, 307, 308)

    fun trustedEndpoint(url: URL): Boolean {
        val host = url.host.lowercase(java.util.Locale.ROOT)
        return url.protocol == "https" && url.userInfo == null && (url.port == -1 || url.port == 443) &&
            (host == "huggingface.co" || host.endsWith(".huggingface.co") ||
                host == "hf.co" || host.endsWith(".hf.co"))
    }

    fun download(
        store: GemmaModelStore,
        progress: (GemmaModelStore.Progress) -> Unit,
        cancelled: () -> Boolean,
        connect: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection }
    ): Long {
        fun checkActive() { if (cancelled()) throw CancellationException() }
        checkActive()
        var endpoint = URL(GemmaModelStore.MODEL_URL)
        for (attempt in 0..5) {
            checkActive()
            if (!trustedEndpoint(endpoint))
                throw GemmaModelStore.ImportFailure(GemmaModelStore.ImportError.SOURCE, "แหล่งดาวน์โหลดโมเดลไม่อยู่ในรายการที่รองรับ")
            val connection = try { connect(endpoint) } catch (_: IOException) {
                checkActive()
                throw GemmaModelStore.ImportFailure(GemmaModelStore.ImportError.NETWORK, "เชื่อมต่อแหล่งโมเดลไม่ได้")
            }
            try {
                connection.requestMethod = "GET"
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 15000
                connection.readTimeout = 20000
                connection.setRequestProperty("Accept-Encoding", "identity")
                val status = connection.responseCode
                checkActive()
                if (status in redirectCodes) {
                    val redirect = connection.getHeaderField("Location")
                        ?: throw GemmaModelStore.ImportFailure(GemmaModelStore.ImportError.HTTP, "ปลายทางไม่ส่งตำแหน่งไฟล์")
                    endpoint = try { URL(endpoint, redirect) }
                    catch (_: Exception) {
                        throw GemmaModelStore.ImportFailure(GemmaModelStore.ImportError.SOURCE, "ตำแหน่งไฟล์ไม่ถูกต้อง")
                    }
                    continue
                }
                if (status != 200)
                    throw GemmaModelStore.ImportFailure(GemmaModelStore.ImportError.HTTP, "ดาวน์โหลดไม่ได้ • HTTP $status")
                val size = connection.getHeaderField("Content-Length")?.toLongOrNull()?.takeIf { it >= 0 }
                val encoding = connection.getHeaderField("Content-Encoding")
                if (encoding != null && !encoding.equals("identity", ignoreCase = true))
                    throw GemmaModelStore.ImportFailure(GemmaModelStore.ImportError.SOURCE, "รูปแบบการส่งไฟล์ไม่รองรับ")
                GemmaModelStore.validateReportedSize(size)
                return connection.inputStream.use {
                    store.importModel(it, size, progress, cancelled)
                }
            } catch (e: GemmaModelStore.ImportFailure) {
                checkActive()
                if (e.kind == GemmaModelStore.ImportError.READ)
                    throw GemmaModelStore.ImportFailure(GemmaModelStore.ImportError.NETWORK, "การเชื่อมต่อขาดระหว่างดาวน์โหลด • ลองใหม่ได้โดยเก็บโมเดลเดิมไว้")
                throw e
            } catch (_: IOException) {
                checkActive()
                throw GemmaModelStore.ImportFailure(GemmaModelStore.ImportError.NETWORK, "การเชื่อมต่อดาวน์โหลดขัดข้อง • ลองใหม่ได้")
            } finally {
                connection.disconnect()
            }
        }
        throw GemmaModelStore.ImportFailure(GemmaModelStore.ImportError.HTTP, "แหล่งดาวน์โหลดเปลี่ยนเส้นทางเกินกำหนด")
    }
}
