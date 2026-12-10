package com.android.abdullah.voicerecorder.mp3.model

enum class Mp3Bitrate(val kbps: Int, val label: String, val description: String) {
    KBPS_48(48, "48 kbps", "Ultra Compact"),
    KBPS_64(64, "64 kbps", "Clear Voice"),
    KBPS_96(96, "96 kbps", "Compact Voice"),
    KBPS_128(128, "128 kbps", "Standard MP3"),
    KBPS_160(160, "160 kbps", "Crisp Audio"),
    KBPS_192(192, "192 kbps", "High Fidelity"),
    KBPS_256(256, "256 kbps", "Studio Balanced"),
    KBPS_320(320, "320 kbps", "Studio Master");

    companion object {
        fun fromKbps(kbps: Int): Mp3Bitrate = entries.find { it.kbps == kbps } ?: KBPS_192
    }
}

enum class Mp3SampleRate(val hz: Int, val label: String) {
    HZ_8000(8000, "8 kHz"),
    HZ_16000(16000, "16 kHz"),
    HZ_22050(22050, "22.05 kHz"),
    HZ_32000(32000, "32 kHz"),
    HZ_44100(44100, "44.1 kHz"),
    HZ_48000(48000, "48 kHz");

    companion object {
        fun fromHz(hz: Int): Mp3SampleRate = entries.find { it.hz == hz } ?: HZ_44100
    }
}

enum class Mp3ChannelMode(val channels: Int, val label: String) {
    MONO(1, "Mono"),
    STEREO(2, "Stereo");

    companion object {
        fun fromChannels(channels: Int): Mp3ChannelMode = entries.find { it.channels == channels } ?: MONO
    }
}

enum class RecordingMicMode(val label: String) {
    STANDARD("Standard (Single Microphone)"),
    INTERVIEW("Interview Mode");

    companion object {
        fun fromName(name: String?): RecordingMicMode =
            entries.find { it.name == name } ?: STANDARD
    }
}

data class RecordingAudioSettings(
    val micMode: RecordingMicMode = RecordingMicMode.STANDARD,
    val noiseReductionEnabled: Boolean = true,
    val noiseCancellingEnabled: Boolean = true,
    val pauseOnTalkBackSpeech: Boolean = true
)

data class RecordingQualityConfig(
    val bitrate: Mp3Bitrate = Mp3Bitrate.KBPS_192,
    val sampleRate: Mp3SampleRate = Mp3SampleRate.HZ_44100,
    val channelMode: Mp3ChannelMode = Mp3ChannelMode.MONO
) {
    val estimatedMbPerMinute: Double
        get() = (bitrate.kbps * 1000.0 / 8.0 * 60.0) / (1024.0 * 1024.0)
}

enum class RecorderStatus {
    IDLE,
    RECORDING,
    PAUSED,
    FINALIZING
}

enum class SortOrder(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
    LONGEST("Longest"),
    LARGEST("Largest")
}

enum class StorageLocation {
    INTERNAL,
    SD_CARD
}

enum class RecordingAudioFormat(
    val extension: String,
    val mimeType: String,
    val label: String
) {
    M4A(extension = "m4a", mimeType = "audio/mp4", label = "M4A"),
    MP3(extension = "mp3", mimeType = "audio/mpeg", label = "MP3");

    companion object {
        fun forStorageLocation(storageLocation: StorageLocation): RecordingAudioFormat =
            when (storageLocation) {
                StorageLocation.INTERNAL -> M4A
                StorageLocation.SD_CARD -> MP3
            }

        fun isSupportedAudioFileName(fileName: String): Boolean =
            fileName.endsWith(".mp3", ignoreCase = true) ||
                fileName.endsWith(".m4a", ignoreCase = true)

        fun fromFileName(fileName: String): RecordingAudioFormat =
            if (fileName.endsWith(".m4a", ignoreCase = true) ||
                fileName.endsWith(".mp4", ignoreCase = true)
            ) {
                M4A
            } else {
                MP3
            }

        fun stripAudioExtension(fileName: String): String {
            val lower = fileName.lowercase()
            return when {
                lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".mp4") ->
                    fileName.dropLast(4)
                else -> fileName
            }
        }
    }
}

enum class AppThemeMode(val label: String) {
    LIGHT("Light Theme"),
    DARK("Dark Theme")
}

data class Mp3Recording(
    val id: String,
    val displayName: String,
    val fileName: String,
    val filePath: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val createdAtMillis: Long,
    val bitrateKbps: Int? = null,
    val contentUri: String? = null,
    val storageLocation: StorageLocation = StorageLocation.INTERNAL
) {
    val audioFormat: RecordingAudioFormat
        get() = RecordingAudioFormat.fromFileName(fileName)
}


data class PlaybackState(
    val activeRecordingId: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1.0f
)
