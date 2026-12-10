package com.android.abdullah.voicerecorder.mp3.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

object AudioHardwareHelper {

    fun getBuiltInMicInputDevices(context: Context): List<AudioDeviceInfo> {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return emptyList()
        return runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
                .filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
                .distinctBy { "${it.id}:${it.address}" }
        }.getOrDefault(emptyList())
    }

    fun getBuiltInMicrophoneCount(context: Context): Int {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return 1

        val inputDeviceCount = runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
                .filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
                .distinctBy { "${it.id}:${it.address}" }
                .size
        }.getOrDefault(0)

        val physicalMicCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                audioManager.microphones
                    .filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
                    .distinctBy { mic ->
                        val addr = runCatching { mic.address }.getOrDefault("")
                        "${mic.id}:$addr:${mic.location}"
                    }
                    .size
            }.getOrDefault(0)
        } else {
            0
        }

        return maxOf(inputDeviceCount, physicalMicCount)
    }

    fun hasMultipleBuiltInMicrophones(context: Context): Boolean {
        return getBuiltInMicrophoneCount(context) >= 2
    }

    /**
     * Selects the two most physically distinct built-in microphones for concurrent Interview Mode
     * (preferring bottom/main + top/back or widest 3D Euclidean separation on API 28+).
     */
    fun selectInterviewMicPair(context: Context): Pair<AudioDeviceInfo, AudioDeviceInfo>? {
        val inputs = getBuiltInMicInputDevices(context)
        if (inputs.size < 2) return null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val micInfos = runCatching {
                audioManager?.microphones
                    ?.filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
                    .orEmpty()
            }.getOrDefault(emptyList())

            if (micInfos.size >= 2) {
                val micByAddress = micInfos.associateBy { runCatching { it.address }.getOrDefault("") }
                var bestPair: Pair<AudioDeviceInfo, AudioDeviceInfo>? = null
                var bestScore = Double.NEGATIVE_INFINITY

                for (i in 0 until inputs.size) {
                    for (j in i + 1 until inputs.size) {
                        val a = inputs[i]
                        val b = inputs[j]
                        val ma = micByAddress[a.address] ?: micInfos.firstOrNull { it.id == a.id }
                        val mb = micByAddress[b.address] ?: micInfos.firstOrNull { it.id == b.id }

                        var score = 0.0
                        if (a.address.isNotBlank() && b.address.isNotBlank() && a.address != b.address) {
                            score += 10.0
                        }
                        if (ma != null && mb != null) {
                            if (ma.location != mb.location) score += 20.0
                            if (ma.directionality != mb.directionality) score += 5.0
                            val pa = runCatching { ma.position }.getOrNull()
                            val pb = runCatching { mb.position }.getOrNull()
                            if (pa != null && pb != null &&
                                pa != android.media.MicrophoneInfo.POSITION_UNKNOWN &&
                                pb != android.media.MicrophoneInfo.POSITION_UNKNOWN
                            ) {
                                val dx = (pa.x - pb.x).toDouble()
                                val dy = (pa.y - pb.y).toDouble()
                                val dz = (pa.z - pb.z).toDouble()
                                score += kotlin.math.sqrt(dx * dx + dy * dy + dz * dz) * 100.0
                            }
                        }
                        if (score > bestScore) {
                            bestScore = score
                            bestPair = a to b
                        }
                    }
                }
                if (bestPair != null) return bestPair
            }
        }

        // Prefer two devices with distinct addresses if available
        for (i in 0 until inputs.size) {
            for (j in i + 1 until inputs.size) {
                if (inputs[i].address != inputs[j].address) {
                    return inputs[i] to inputs[j]
                }
            }
        }
        return inputs[0] to inputs[1]
    }
}

