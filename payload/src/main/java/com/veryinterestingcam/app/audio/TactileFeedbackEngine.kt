package com.veryinterestingcam.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Low-latency mechanical sound & haptic feedback engine powered by preloaded static AudioTracks
 * and crisp VibrationEffect pulses (including subtle dial detent and preset knob vibration).
 */
class TactileFeedbackEngine(context: Context) {

    @Volatile var soundEnabled: Boolean = true
    @Volatile var hapticsEnabled: Boolean = true
    @Volatile private var lastDialVibeAtMs: Long = 0L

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
        vibrateDial(durationMs = DIAL_TICK_MS, amplitude = DIAL_TICK_AMP)
    }

    fun playShutterClick() {
        replay(shutterTrack)
        vibrate(style = HapticStyle.HEAVY_CLICK, fallbackMs = 26L, fallbackAmp = 210)
    }

    fun playToggleClack() {
        replay(toggleTrack)
        vibrate(style = HapticStyle.CLICK, fallbackMs = 14L, fallbackAmp = 120)
    }

    fun playPresetSnap() {
        replay(presetTrack)
        vibrateDial(durationMs = PRESET_SNAP_MS, amplitude = PRESET_SNAP_AMP)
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

    private fun vibrateDial(durationMs: Long, amplitude: Int) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastDialVibeAtMs < MIN_DIAL_VIBE_INTERVAL_MS) return
        lastDialVibeAtMs = now
        vibrateOneShot(durationMs, amplitude)
    }

    private fun vibrate(style: HapticStyle, fallbackMs: Long, fallbackAmp: Int) {
        if (style == HapticStyle.HEAVY_CLICK && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            dispatchVibration(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
            return
        }
        vibrateOneShot(fallbackMs, fallbackAmp)
    }

    private fun vibrateOneShot(durationMs: Long, amplitude: Int) {
        val vib = vibrator ?: return
        val resolvedAmp = if (vib.hasAmplitudeControl()) {
            amplitude.coerceIn(1, 255)
        } else {
            VibrationEffect.DEFAULT_AMPLITUDE
        }
        dispatchVibration(VibrationEffect.createOneShot(durationMs, resolvedAmp))
    }

    private fun dispatchVibration(effect: VibrationEffect) {
        if (!hapticsEnabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK)
                    .build()
                vib.vibrate(effect, attrs)
            } else {
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                vib.vibrate(effect, audioAttrs)
            }
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val DIAL_TICK_MS = 12L
        private const val DIAL_TICK_AMP = 85
        private const val PRESET_SNAP_MS = 16L
        private const val PRESET_SNAP_AMP = 115
        private const val MIN_DIAL_VIBE_INTERVAL_MS = 18L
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
