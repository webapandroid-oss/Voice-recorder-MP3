package com.android.abdullah.voicerecorder.mp3.audio

import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max

class AudioPreProcessor {

    private val noiseSuppressors = mutableListOf<NoiseSuppressor>()
    private val echoCancelers = mutableListOf<AcousticEchoCanceler>()

    private val hpPrevIn = FloatArray(2)
    private val hpPrevOut = FloatArray(2)
    private val presencePrevIn = FloatArray(2)
    private val presencePrevOut = FloatArray(2)
    private val env = FloatArray(2)
    private val gateGain = FloatArray(2) { 1.0f }
    private val noiseFloor = FloatArray(2) { 55f }
    private val holdSamplesRemaining = IntArray(2)

    fun attachToAudioSession(
        audioSessionId: Int,
        noiseReductionEnabled: Boolean,
        noiseCancellingEnabled: Boolean,
        isInterviewMode: Boolean = false
    ) {
        // In Interview Mode, skip stock VoIP NoiseSuppressor and AcousticEchoCanceler so they do not
        // introduce watery noise artifacts or attenuate off-axis/distant voices. Studio PCM DSP handles it cleanly.
        if (audioSessionId == 0 || isInterviewMode) return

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
     * Artifact-free real-time PCM pre-processing calibrated by sample rate and recording mode:
     * - When [noiseCancellingEnabled] is true: applies a sample-rate-calibrated high-pass filter
     *   (95 Hz in Interview Mode / 75 Hz in Standard Mode) to strip rumble/hum, plus subtle vocal
     *   presence clarity (~2.2 kHz shelf) in Interview Mode so distant/dual voices remain crisp.
     * - When [noiseReductionEnabled] is true: uses per-channel envelope tracking + adaptive noise
     *   floor + hangover hold timer instead of per-sample gating so speech waveforms stay smooth
     *   and unchopped while steady background noise is gently attenuated during pauses.
     */
    fun processPcm16InPlace(
        samples: ShortArray,
        sampleCount: Int,
        channels: Int,
        sampleRateHz: Int = 44100,
        isInterviewMode: Boolean = false,
        noiseReductionEnabled: Boolean = true,
        noiseCancellingEnabled: Boolean = true
    ) {
        if (sampleCount <= 0 || (!noiseReductionEnabled && !noiseCancellingEnabled)) return

        val chCount = channels.coerceIn(1, 2)
        val sr = sampleRateHz.coerceIn(8000, 96000).toFloat()
        val dt = 1f / sr

        val hpCutoffHz = if (isInterviewMode) 95f else 75f
        val hpRc = 1f / (2f * PI.toFloat() * hpCutoffHz)
        val hpAlpha = (hpRc / (hpRc + dt)).coerceIn(0.85f, 0.999f)

        val clarityRc = 1f / (2f * PI.toFloat() * 2200f)
        val clarityAlpha = (clarityRc / (clarityRc + dt)).coerceIn(0.45f, 0.99f)
        val clarityMix = 0.25f

        val envAttack = (1f - exp(-1f / (0.004f * sr))).coerceIn(0.001f, 0.5f)
        val envRelease = (1f - exp(-1f / (0.110f * sr))).coerceIn(0.0001f, 0.2f)
        val gainAttack = (1f - exp(-1f / (0.003f * sr))).coerceIn(0.001f, 0.5f)
        val gainRelease = (1f - exp(-1f / (0.180f * sr))).coerceIn(0.0001f, 0.1f)
        val hangoverSamples = ((if (isInterviewMode) 0.240f else 0.160f) * sr).toInt()
        val floorMin = if (isInterviewMode) 30f else 40f
        val floorMax = if (isInterviewMode) 210f else 260f
        val minOpenThresh = if (isInterviewMode) 85f else 110f
        val minCloseThresh = if (isInterviewMode) 45f else 60f
        val floorAttenuationGain = if (isInterviewMode) 0.62f else 0.45f

        for (i in 0 until sampleCount) {
            val ch = i % chCount
            var x = samples[i].toFloat()

            if (noiseCancellingEnabled) {
                val hpY = hpAlpha * (hpPrevOut[ch] + x - hpPrevIn[ch])
                hpPrevIn[ch] = x
                hpPrevOut[ch] = hpY
                x = hpY

                if (isInterviewMode) {
                    val hiBand = clarityAlpha * (presencePrevOut[ch] + x - presencePrevIn[ch])
                    presencePrevIn[ch] = x
                    presencePrevOut[ch] = hiBand
                    x += hiBand * clarityMix
                }
            }

            if (noiseReductionEnabled) {
                val mag = abs(x)
                val ePrev = env[ch]
                val eAlpha = if (mag > ePrev) envAttack else envRelease
                val eNow = ePrev + (mag - ePrev) * eAlpha
                env[ch] = eNow

                val currentFloor = noiseFloor[ch]
                if (eNow < currentFloor) {
                    noiseFloor[ch] = (currentFloor + (eNow - currentFloor) * 0.002f)
                        .coerceIn(floorMin, floorMax)
                } else if (eNow < currentFloor * 1.85f) {
                    noiseFloor[ch] = (currentFloor + (eNow - currentFloor) * 0.00015f)
                        .coerceIn(floorMin, floorMax)
                }

                val activeFloor = noiseFloor[ch]
                val openThresh = max(minOpenThresh, activeFloor * 2.15f)
                val closeThresh = max(minCloseThresh, activeFloor * 1.25f)

                val targetGain = when {
                    eNow >= openThresh -> {
                        holdSamplesRemaining[ch] = hangoverSamples
                        1.0f
                    }
                    holdSamplesRemaining[ch] > 0 -> {
                        holdSamplesRemaining[ch]--
                        1.0f
                    }
                    eNow <= closeThresh -> floorAttenuationGain
                    else -> {
                        val t = (eNow - closeThresh) / (openThresh - closeThresh).coerceAtLeast(1f)
                        floorAttenuationGain + t * (1.0f - floorAttenuationGain)
                    }
                }

                val gPrev = gateGain[ch]
                val gAlpha = if (targetGain > gPrev) gainAttack else gainRelease
                val gNow = gPrev + (targetGain - gPrev) * gAlpha
                gateGain[ch] = gNow
                x *= gNow
            }

            val clamped = softClampPcm16(x)
            samples[i] = clamped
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

    companion object {
        internal fun softClampPcm16(sample: Float): Short {
            val absVal = abs(sample)
            val shaped = if (absVal > 29000f) {
                val excess = absVal - 29000f
                val compressed = 29000f + (excess / (1f + excess / 3767f))
                if (sample >= 0f) compressed else -compressed
            } else {
                sample
            }
            return shaped.toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
    }
}
