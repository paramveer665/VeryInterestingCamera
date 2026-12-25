package com.veryinterestingcam.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Low-latency mechanical sound & haptic feedback engine powered by preloaded static AudioTracks
 * and crisp VibrationEffect clicks.
 */
class TactileFeedbackEngine(context: Context) {

    @Volatile var soundEnabled: Boolean = true
    @Volatile var hapticsEnabled: Boolean = true

    private val vibrator: Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (_: Throwable) {
        null
    }

    private val dialTrack = createStaticTrack(TactileSoundSynthesizer.generateDialTickPcm())
    private val shutterTrack = createStaticTrack(TactileSoundSynthesizer.generateShutterClickPcm())
    private val toggleTrack = createStaticTrack(TactileSoundSynthesizer.generateToggleClackPcm())
    private val presetTrack = createStaticTrack(TactileSoundSynthesizer.generatePresetSnapPcm())

    private enum class HapticStyle { TICK, CLICK, HEAVY_CLICK }

    fun playDialTick() {
        replay(dialTrack)
        vibrate(style = HapticStyle.TICK, fallbackMs = 8L, fallbackAmp = 90)
    }

    fun playShutterClick() {
        replay(shutterTrack)
        vibrate(style = HapticStyle.HEAVY_CLICK, fallbackMs = 26L, fallbackAmp = 210)
    }

    fun playToggleClack() {
        replay(toggleTrack)
        vibrate(style = HapticStyle.CLICK, fallbackMs = 12L, fallbackAmp = 140)
    }

    fun playPresetSnap() {
        replay(presetTrack)
        vibrate(style = HapticStyle.CLICK, fallbackMs = 16L, fallbackAmp = 160)
    }

    fun release() {
        listOf(dialTrack, shutterTrack, toggleTrack, presetTrack).forEach { track ->
            try {
                track?.stop()
                track?.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun replay(track: AudioTrack?) {
        if (!soundEnabled || track == null) return
        try {
            track.stop()
            track.reloadStaticData()
            track.play()
        } catch (_: Throwable) {
            // Non-fatal audio replay failure
        }
    }

    private fun vibrate(style: HapticStyle, fallbackMs: Long, fallbackAmp: Int) {
        if (!hapticsEnabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val predefined = when (style) {
                    HapticStyle.TICK -> VibrationEffect.EFFECT_TICK
                    HapticStyle.CLICK -> VibrationEffect.EFFECT_CLICK
                    HapticStyle.HEAVY_CLICK -> VibrationEffect.EFFECT_HEAVY_CLICK
                }
                vib.vibrate(VibrationEffect.createPredefined(predefined))
            } else {
                vib.vibrate(VibrationEffect.createOneShot(fallbackMs, fallbackAmp))
            }
        } catch (_: Throwable) {
        }
    }

    private fun createStaticTrack(pcm: ShortArray): AudioTrack? {
        return try {
            val byteSize = pcm.size * 2
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(TactileSoundSynthesizer.SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            val track = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(byteSize)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(pcm, 0, pcm.size)
            track
        } catch (_: Throwable) {
            null
        }
    }
}
