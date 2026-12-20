package com.pearparinya.automovie.localai

import java.io.File

/** Normal debug and every release have no native experimental runtime. */
internal object GemmaRuntimeFactory {
    fun create(model: File): GemmaStoryShadow? = null
}
