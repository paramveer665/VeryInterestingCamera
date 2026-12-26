package com.veryinterestingcam.app

import android.app.Application
import androidx.activity.ComponentActivity
import com.veryinterestingcam.app.hotswap.HotSwapPayloadManager

object HostBridgeFactory {
    fun create(application: Application, activity: ComponentActivity): ShellHostBridge {
        return HotSwapPayloadManager(application, activity)
    }
}
