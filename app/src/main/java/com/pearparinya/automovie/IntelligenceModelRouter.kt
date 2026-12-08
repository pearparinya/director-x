package com.pearparinya.automovie

/** Shared deterministic route selection; credentials and provider-specific retry policy stay with callers. */
internal object IntelligenceModelRouter {
    data class RouteScore(val checkpoint: Boolean, val delayMillis: Long, val failures: Int,
                          val latencyMillis: Long, val previousWriter: Boolean)
    fun <T> rank(routes: List<T>, score: (T) -> RouteScore): List<T> =
        routes.map { it to score(it) }.sortedWith(
            compareBy<Pair<T,RouteScore>> { if(it.second.checkpoint) 0 else 1 }
                .thenBy { if(it.second.checkpoint) 0L else it.second.delayMillis }
                .thenBy { it.second.failures }
                .thenBy { it.second.latencyMillis }
                .thenBy { if(it.second.previousWriter) 0 else 1 }
        ).map { it.first }

    fun imageEligible(freeConfirmed: Boolean, supportsReference: Boolean,
                      requiresReference: Boolean, remaining: Int?): Boolean =
        freeConfirmed && (!requiresReference || supportsReference) && remaining != null && remaining > 0

    /** A blocked preferred provider remains blocked; do not route around a known quota restriction. */
    fun <T,P> select(order: List<P>, candidates: List<T>, provider: (T) -> P,
                     blocked: (P) -> Boolean, cursor: Int): T? {
        for (p in order) {
            val matches = candidates.filter { provider(it) == p }
            if (matches.isEmpty()) continue
            check(!blocked(p)) { "API อยู่ระหว่างพักตามโควตา กรุณาลองภายหลัง" }
            return matches[Math.floorMod(cursor,matches.size)]
        }
        return null
    }
}
