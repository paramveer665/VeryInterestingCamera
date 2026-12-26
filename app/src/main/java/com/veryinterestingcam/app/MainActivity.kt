package com.veryinterestingcam.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import kotlinx.coroutines.delay

/**
 * Ultra-thin permanent Shell Activity (~60 lines).
 * Hosts either the hot-swappable `InMemoryDexClassLoader` payload (`sideload` flavor)
 * or the statically linked `:payload` module (`play` flavor).
 */
class MainActivity : ComponentActivity() {

    private lateinit var bridge: ShellHostBridge
    private var previousExceptionHandler: Thread.UncaughtExceptionHandler? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        bridge = HostBridgeFactory.create(application, this)
        previousExceptionHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                bridge.handleUncaughtException(throwable)
            } catch (_: Throwable) {
                // Best-effort crash-loop quarantine recording
            }
            previousExceptionHandler?.uncaughtException(thread, throwable)
        }

        setContent {
            val generation by bridge.payloadGeneration.collectAsState()
            val entryPoint by bridge.activeEntryPoint.collectAsState()
            key(generation) {
                LaunchedEffect(generation) {
                    delay(2500L)
                    bridge.markCurrentBootHealthy()
                }
                entryPoint.Content()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        bridge.activeEntryPoint.value.onResume()
        bridge.onHostResume()
    }

    override fun onPause() {
        bridge.onHostPause()
        bridge.activeEntryPoint.value.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        previousExceptionHandler?.let { Thread.setDefaultUncaughtExceptionHandler(it) }
        bridge.onHostDestroy()
        bridge.activeEntryPoint.value.onDestroy()
        super.onDestroy()
    }
}
