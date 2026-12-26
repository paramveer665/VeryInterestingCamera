package com.veryinterestingcam.app

import com.veryinterestingcam.host.ViCamPayloadEntryPoint
import kotlinx.coroutines.flow.StateFlow

/**
 * Flavor-neutral bridge contract implemented separately by `sideload` (hot-swap engine)
 * and `play` (direct compiled-in payload).
 */
interface ShellHostBridge {
    val payloadGeneration: StateFlow<Int>
    val activeEntryPoint: StateFlow<ViCamPayloadEntryPoint>
    fun onHostResume()
    fun onHostPause()
    fun onHostDestroy()
    fun markCurrentBootHealthy()
    fun handleUncaughtException(throwable: Throwable)
}
