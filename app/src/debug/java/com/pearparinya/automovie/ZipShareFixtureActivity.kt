package com.pearparinya.automovie

/** Debug-only resolver target; never reads or transfers incoming data. */
class ZipShareFixtureActivity : android.app.Activity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        finish()
    }
}
