package com.pearparinya.automovie

import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/** Recovery entrypoints never reset a job or change the selected engine implicitly. */
internal object RecoveryHub {
    fun samePost(saved:JSONObject,fresh:JSONObject?):Boolean =
        fresh!=null && saved.optString("jobId").isNotBlank() &&
            listOf("jobId","postId","topic","size","history","state","clientCallsLifetime","httpPostsLifetime")
                .all { saved.optString(it)==fresh.optString(it) }

    fun postBudgetExhausted(row:JSONObject):Boolean =
        row.optInt("clientCallsLifetime")>=7
}

/** No second Hybrid post writer may start while the original worker is unwinding. */
internal object HybridPostExecution {
    private val active=AtomicBoolean(false)
    fun start():Boolean=active.compareAndSet(false,true)
    fun running():Boolean=active.get()
    fun finish() { active.set(false) }
}
