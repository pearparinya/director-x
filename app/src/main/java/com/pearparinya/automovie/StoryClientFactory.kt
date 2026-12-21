package com.pearparinya.automovie

internal object StoryClientFactory {
    // In-memory instrumentation override; never sourced from persisted settings or intents.
    @Volatile internal var debugGroqConnection: (() -> java.net.HttpURLConnection)? = null

    fun create(provider: StoryProvider,key: String,model: String,cancelled: () -> Boolean,
        onWait: (Int)->Unit = {},onRetry: (String)->Unit = {},automaticRetry: Boolean = true, context: android.content.Context? = null): StoryTextClient =
        when(provider) {
            StoryProvider.GROQ -> {
                val override=if(context!=null && (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0) debugGroqConnection else null
                if(override==null) GroqClient(key,model,cancelled,onWait,onRetry,automaticRetry)
                else GroqClient(key,model,cancelled,onWait,onRetry,automaticRetry,openConnection=override)
            }
            StoryProvider.GEMINI -> {
                if(context==null) GeminiClient(key,model,cancelled,onRetry,automaticRetry)
                else {
                    val configured=GeminiSettings.configured(context)
                    val slots=configured.map { (number,secret) ->
                        GeminiPoolClient.Slot(number,GeminiClient(secret,model,cancelled,onRetry,false)) { GeminiPacing.keyCooldownMillis(secret) }
                    }
                    GeminiPoolClient(slots,{ GeminiKeyPool.next(context).first },cancelled,
                        { number -> onRetry("กำลังทำต่อด้วย Gemini คีย์ช่องที่ $number") },automaticRetry,onRetry)
                }
            }
            else -> {
                require(provider in StoryProvider.activeProviders) { "API นี้ไม่เปิดใช้งานแล้ว • เลือก API อื่นในการตั้งค่า" }
                CompatibleStoryClient(provider.extra()!!.service,key,model,cancelled,onRetry,automaticRetry)
            }
        }
}

/** Counts application-level HTTP POST attempts, including retries, without retaining secrets. */
object StoryHttpAttempts {
    private val counts = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicLong>()
    private data class Scope(val counter: java.util.concurrent.atomic.AtomicLong, val persist: () -> Unit)
    private val scope = ThreadLocal<Scope>()
    fun bind(counter: java.util.concurrent.atomic.AtomicLong, persist: () -> Unit = {}) { check(scope.get()==null); scope.set(Scope(counter,persist)) }
    fun unbind() { scope.remove() }
    fun record(provider: String) {
        counts.computeIfAbsent(provider) { java.util.concurrent.atomic.AtomicLong() }.incrementAndGet()
        scope.get()?.let { it.counter.incrementAndGet(); it.persist() }
        AiStatusMonitor.apiAttempt(provider)
    }
    fun total(): Long = counts.values.sumOf { it.get() }
    fun count(provider: String): Long = counts[provider]?.get() ?: 0L
}
