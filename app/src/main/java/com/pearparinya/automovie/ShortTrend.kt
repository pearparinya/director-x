package com.pearparinya.automovie

import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URI
import java.time.OffsetDateTime
import java.time.ZoneId
import javax.net.ssl.HttpsURLConnection

/** Verify a dated article only. One article is never evidence of popularity. */
internal object ShortTrend {
    private val publishers = setOf("www.thaipbs.or.th","www.bbc.com","www.reuters.com")
    private const val maxBytes = 1024 * 1024
    private fun allowed(uri:URI) = uri.scheme=="https" && uri.host in publishers &&
        uri.userInfo==null && uri.port in listOf(-1,443) && uri.rawQuery==null && uri.path.length>1

    fun fetch(reference:JSONObject,post:JSONObject):JSONObject {
        val uri=URI(reference.getString("url"))
        val result=ShortFeedback.trendReference(uri.toString(),reference.getString("date"),
            reference.getString("note"),System.currentTimeMillis())
        if(!allowed(uri)) return result.put("access","unsupported")
        return runCatching {
            val connection=uri.toURL().openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects=false
                connection.useCaches=false
                connection.connectTimeout=5000
                connection.readTimeout=5000
                val code=connection.responseCode
                result.put("httpStatus",code)
                require(code==200 && connection.contentType.orEmpty().substringBefore(";").trim().equals("text/html",true))
                val bytes=java.io.ByteArrayOutputStream()
                val deadline=System.nanoTime()+10_000_000_000L
                connection.inputStream.use { stream ->
                    val buffer=ByteArray(8192)
                    while(true) {
                        check(System.nanoTime()<deadline)
                        val n=stream.read(buffer)
                        if(n<0) break
                        require(bytes.size()+n<=maxBytes)
                        bytes.write(buffer,0,n)
                    }
                }
                val page=Jsoup.parse(bytes.toByteArray().inputStream(),null,uri.toString())
                val date=page.selectFirst("meta[property=article:published_time]")?.attr("content").orEmpty()
                val title=page.selectFirst("meta[property=og:title]")?.attr("content").orEmpty()
                result.put("access","available").put("fetchedAt",System.currentTimeMillis())
                    .put("publishedAt",date.take(64)).put("headline",title.take(500))
                if(verified(result,post,System.currentTimeMillis())) result.put("status","verified_article")
                result
            } finally { connection.disconnect() }
        }.getOrElse { result.put("access","unavailable") }
    }

    fun verified(ref:JSONObject,post:JSONObject,now:Long):Boolean = runCatching {
        val uri=URI(ref.getString("url"))
        val fetched=ref.getLong("fetchedAt")
        val published=OffsetDateTime.parse(ref.getString("publishedAt")).toInstant()
        val zone=ZoneId.of("Asia/Bangkok")
        val keyword=ref.getString("note").trim()
        val title=ref.getString("headline")
        allowed(uri) && uri.host==ref.getString("source") && ref.getString("access")=="available" &&
            ref.getInt("httpStatus")==200 && fetched in (now-86400000L)..now &&
            published.toEpochMilli() in (now-7*86400000L)..fetched &&
            published.atZone(zone).toLocalDate().toString()==ref.getString("date") &&
            keyword.length in 4..100 && keyword.any { it.isLetter() } && title.contains(keyword,true) &&
            listOf("title","topic","caption").any { post.optString(it).contains(keyword,true) }
    }.getOrDefault(false)
}
