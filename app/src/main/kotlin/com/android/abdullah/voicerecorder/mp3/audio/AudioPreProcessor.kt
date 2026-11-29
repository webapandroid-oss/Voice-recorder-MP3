package com.android.abdullah.voicerecorder.mp3.audio

import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import kotlin.math.abs

class AudioPreProcessor {

    private val noiseSuppressors = mutableListOf<NoiseSuppressor>()
    private val echoCancelers = mutableListOf<AcousticEchoCanceler>()

    private val prevIn = FloatArray(2)
    private val prevOut = FloatArray(2)
    private var gateGain = 1.0f

    fun attachToAudioSession(
        audioSessionId: Int,
        noiseReductionEnabled: Boolean,
        noiseCancellingEnabled: Boolean
    ) {
        if (audioSessionId == 0) return

        runCatching {
            if (NoiseSuppressor.isAvailable()) {
                NoiseSuppressor.create(audioSessionId)?.let { ns ->
                    ns.enabled = noiseReductionEnabled
                    noiseSuppressors.add(ns)
                }
            }
        }

        runCatching {
            if (AcousticEchoCanceler.isAvailable()) {
                AcousticEchoCanceler.create(audioSessionId)?.let { aec ->
                    aec.enabled = noiseCancellingEnabled
                    echoCancelers.add(aec)
                }
            }
        }
    }

    fun updateEnabled(noiseReductionEnabled: Boolean, noiseCancellingEnabled: Boolean) {
        noiseSuppressors.forEach { ns ->
            runCatching { ns.enabled = noiseReductionEnabled }
        }
        echoCancelers.forEach { aec ->
            runCatching { aec.enabled = noiseCancellingEnabled }
        }
    }

    /**
     * Lightweight in-place DSP reinforcement:
     * - When [noiseCancellingEnabled] is true, applies a gentle DC/low-rumble high-pass filter (~60 Hz).
     * - When [noiseReductionEnabled] is true, applies a smooth soft-knee floor attenuator for hiss < -48 dBFS.
     */
    fun processPcm16InPlace(
        samples: ShortArray,
        sampleCount: Int,
        channels: Int,
        noiseReductionEnabled: Boolean,
        noiseCancellingEnabled: Boolean
    ) {
        if (sampleCount <= 0 || (!noiseReductionEnabled && !noiseCancellingEnabled)) return

        val chCount = channels.coerceIn(1, 2)
        val hpAlpha = 0.992f
        val noiseFloorThreshold = 130f // ~ -48 dBFS on 16-bit PCM

        for (i in 0 until sampleCount) {
            val ch = i % chCount
            var x = samples[i].toFloat()

            if (noiseCancellingEnabled) {
                val y = hpAlpha * (prevOut[ch] + x - prevIn[ch])
                prevIn[ch] = x
                prevOut[ch] = y
                x = y
            }

            if (noiseReductionEnabled) {
                val mag = abs(x)
                val targetGain = if (mag < noiseFloorThreshold) 0.35f else 1.0f
                val coeff = if (targetGain < gateGain) 0.02f else 0.15f
                gateGain += (targetGain - gateGain) * coeff
                x *= gateGain
            }

            val clamped = x.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            samples[i] = clamped.toShort()
        }
    }

    fun release() {
        noiseSuppressors.forEach { ns ->
            runCatching { ns.release() }
        }
        noiseSuppressors.clear()
        echoCancelers.forEach { aec ->
            runCatching { aec.release() }
        }
        echoCancelers.clear()
    }
}
