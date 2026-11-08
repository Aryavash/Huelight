package dev.beam.lights.ble

import android.os.SystemClock
import android.util.Log

/** Tiny timing log (`adb logcat -s BeamPerf`) for measuring tap-to-light latency. */
object Perf {
    const val TAG = "BeamPerf"
    fun now() = SystemClock.elapsedRealtime()
    fun log(what: String, since: Long) {
        Log.d(TAG, "$what +${now() - since}ms")
    }
}
