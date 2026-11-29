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
}
