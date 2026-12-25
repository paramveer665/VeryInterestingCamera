package com.veryinterestingcam.app.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure-Kotlin procedural audio synthesizer for crisp, Braun/Leica-inspired tactile mechanical sounds.
 * All waveforms are 44.1 kHz, 16-bit signed mono PCM.
 */
object TactileSoundSynthesizer {

    const val SAMPLE_RATE = 44100

    /** Crisp 8ms knurled dial detent tick. */
    fun generateDialTickPcm(): ShortArray {
        val samples = (SAMPLE_RATE * 0.009).roundToInt()
        val out = ShortArray(samples)
        for (i in 0 until samples) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 520.0)
            val body = sin(2.0 * PI * 3100.0 * t) * 0.55 +
                sin(2.0 * PI * 6450.0 * t) * 0.30 +
                deterministicNoise(i) * 0.25 * exp(-t * 1400.0)
            out[i] = (body * env * 14000.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    /** Dual-stage mechanical leaf shutter click + damped chassis thud (~52ms). */
    fun generateShutterClickPcm(): ShortArray {
        val samples = (SAMPLE_RATE * 0.056).roundToInt()
        val out = ShortArray(samples)
        for (i in 0 until samples) {
            val t = i.toDouble() / SAMPLE_RATE
            // Blade open snap at t = 0
            val openSnap = (sin(2.0 * PI * 1850.0 * t) * 0.4 + deterministicNoise(i) * 0.7) * exp(-t * 280.0)
            // Damped body resonance
            val thud = sin(2.0 * PI * 165.0 * t) * 0.55 * exp(-t * 85.0)
            // Blade close click at t = 0.022s
            val t2 = t - 0.022
            val closeSnap = if (t2 >= 0.0) {
                (sin(2.0 * PI * 2400.0 * t2) * 0.38 + deterministicNoise(i + 911) * 0.55) * exp(-t2 * 340.0)
            } else 0.0

            val mixed = (openSnap * 0.72 + thud * 0.65 + closeSnap * 0.68)
            out[i] = (mixed * 21000.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    /** Tactile ceramic keycap toggle clack (~14ms). */
    fun generateToggleClackPcm(): ShortArray {
        val samples = (SAMPLE_RATE * 0.014).roundToInt()
        val out = ShortArray(samples)
        for (i in 0 until samples) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 360.0)
            val sig = sin(2.0 * PI * 1280.0 * t) * 0.5 +
                sin(2.0 * PI * 2900.0 * t) * 0.35 +
                deterministicNoise(i + 37) * 0.22 * exp(-t * 900.0)
            out[i] = (sig * env * 16500.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    /** Warm metallic lock-in snap for switching presets (~18ms). */
    fun generatePresetSnapPcm(): ShortArray {
        val samples = (SAMPLE_RATE * 0.018).roundToInt()
        val out = ShortArray(samples)
        for (i in 0 until samples) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 260.0)
            val sig = sin(2.0 * PI * 860.0 * t) * 0.45 +
                sin(2.0 * PI * 1720.0 * t) * 0.35 +
                sin(2.0 * PI * 4200.0 * t) * 0.20 * exp(-t * 800.0)
            out[i] = (sig * env * 15500.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun deterministicNoise(seed: Int): Double {
        var x = (seed * 1103515245 + 12345) and 0x7fffffff
        x = (x ushr 16) xor x
        return (x and 0xffff) / 32767.5 - 1.0
    }
}
