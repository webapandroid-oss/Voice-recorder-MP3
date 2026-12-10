package com.android.abdullah.voicerecorder.mp3.audio

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Dual-microphone interview DSP mixer:
 * - Removes per-mic DC offset so summing two mics never shifts baseline.
 * - Smoothly auto-levels microphone RMS envelopes (0.85x .. 1.65x) so distant speakers stay clear.
 * - Detects prolonged secondary HAL silence (common when OEM HAL drops a second AudioRecord stream)
 *   so capture can automatically avoid -6 dB attenuation or silent right channel.
 */
internal class DualMicInterviewMixer {

    private var dcPrevIn1 = 0f
    private var dcPrevOut1 = 0f
    private var dcPrevIn2 = 0f
    private var dcPrevOut2 = 0f

    private var rmsEnv1 = 0f
    private var rmsEnv2 = 0f
    private var gain1 = 1f
    private var gain2 = 1f

    private var filtered1 = FloatArray(0)
    private var filtered2 = FloatArray(0)

    private var consecutiveSecondarySilentChunks = 0
    var secondaryStreamSilent: Boolean = false
        private set

    fun mixDualMic(
        primaryPcm: ShortArray,
        primarySamples: Int,
        secondaryPcm: ShortArray,
        secondarySamples: Int,
        outPcm: ShortArray,
        outChannels: Int
    ): Int {
        if (primarySamples <= 0) return 0

        val hasSecondary = secondarySamples > 0
        val commonFrames = if (hasSecondary) minOf(primarySamples, secondarySamples) else primarySamples
        if (commonFrames <= 0) return 0

        if (filtered1.size < commonFrames) filtered1 = FloatArray(commonFrames)
        if (hasSecondary && filtered2.size < commonFrames) filtered2 = FloatArray(commonFrames)

        var sumSq1 = 0.0
        var sumSq2 = 0.0
        var maxAbs2 = 0

        for (i in 0 until commonFrames) {
            val raw1 = primaryPcm[i].toFloat()
            val hp1 = raw1 - dcPrevIn1 + 0.995f * dcPrevOut1
            dcPrevIn1 = raw1
            dcPrevOut1 = hp1
            filtered1[i] = hp1
            sumSq1 += hp1 * hp1

            if (hasSecondary) {
                val raw2 = secondaryPcm[i].toFloat()
                val rawAbs2 = abs(raw2.toInt())
                if (rawAbs2 > maxAbs2) maxAbs2 = rawAbs2
                val hp2 = raw2 - dcPrevIn2 + 0.995f * dcPrevOut2
                dcPrevIn2 = raw2
                dcPrevOut2 = hp2
                filtered2[i] = hp2
                sumSq2 += hp2 * hp2
            }
        }

        val rms1 = sqrt(sumSq1 / commonFrames).toFloat()
        val rms2 = if (hasSecondary) sqrt(sumSq2 / commonFrames).toFloat() else 0f

        if (!hasSecondary || (maxAbs2 <= 2 && rms1 > 30f)) {
            consecutiveSecondarySilentChunks++
            if (consecutiveSecondarySilentChunks >= SILENT_CHUNK_THRESHOLD) {
                secondaryStreamSilent = true
            }
        } else if (maxAbs2 > 2) {
            consecutiveSecondarySilentChunks = 0
            secondaryStreamSilent = false
        }

        // Smooth RMS tracking for gentle gain balancing
        rmsEnv1 = if (rmsEnv1 == 0f) rms1 else rmsEnv1 * 0.85f + rms1 * 0.15f
        rmsEnv2 = if (!hasSecondary) 0f else if (rmsEnv2 == 0f) rms2 else rmsEnv2 * 0.85f + rms2 * 0.15f

        val useDualActive = hasSecondary && !secondaryStreamSilent
        if (useDualActive && rmsEnv1 > 40f && rmsEnv2 > 40f) {
            val targetRms = maxOf(rmsEnv1, rmsEnv2)
            val targetGain1 = (targetRms / rmsEnv1).coerceIn(0.85f, 1.65f)
            val targetGain2 = (targetRms / rmsEnv2).coerceIn(0.85f, 1.65f)
            gain1 = gain1 * 0.88f + targetGain1 * 0.12f
            gain2 = gain2 * 0.88f + targetGain2 * 0.12f
        } else {
            gain1 = gain1 * 0.9f + 0.1f
            gain2 = gain2 * 0.9f + 0.1f
        }

        return if (outChannels == 2) {
            for (i in 0 until commonFrames) {
                val s1 = filtered1[i] * gain1
                val s2 = if (useDualActive) filtered2[i] * gain2 else s1
                outPcm[i * 2] = AudioPreProcessor.softClampPcm16(s1)
                outPcm[i * 2 + 1] = AudioPreProcessor.softClampPcm16(s2)
            }
            commonFrames * 2
        } else {
            for (i in 0 until commonFrames) {
                val s1 = filtered1[i] * gain1
                val mixed = if (useDualActive) {
                    (s1 + filtered2[i] * gain2) * 0.65f
                } else {
                    s1
                }
                outPcm[i] = AudioPreProcessor.softClampPcm16(mixed)
            }
            commonFrames
        }
    }

    private companion object {
        const val SILENT_CHUNK_THRESHOLD = 25 // ~500 ms at 20 ms chunks
    }
}
