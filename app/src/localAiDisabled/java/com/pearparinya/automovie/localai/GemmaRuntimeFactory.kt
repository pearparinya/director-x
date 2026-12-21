package com.pearparinya.automovie.localai

import java.io.File

/** Normal debug and every release have no native experimental runtime. */
internal object GemmaRuntimeFactory {
    const val available = false
    fun create(model: File): GemmaStoryShadow? = null
}
