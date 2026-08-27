package io.shelldroid.feature.herdr

import android.util.Log

/** Debug-only, metadata-only diagnostics for the Herdr connection flow. */
object HerdrDiagnostics {
    private const val TAG = "HerdrDiagnostic"

    fun log(event: String) {
        if (BuildConfig.DEBUG) Log.d(TAG, event)
    }
}
