package com.android.abdullah.voicerecorder.mp3

import com.android.abdullah.voicerecorder.mp3.audio.DualMicInterviewMixer
import com.android.abdullah.voicerecorder.mp3.audio.FfmpegMp3Native
import com.android.abdullah.voicerecorder.mp3.audio.Mp3Encoder
import com.android.abdullah.voicerecorder.mp3.data.GitHubUpdateRepository
import com.android.abdullah.voicerecorder.mp3.data.ParsedApkAsset
import com.android.abdullah.voicerecorder.mp3.model.ApkVariant
import com.android.abdullah.voicerecorder.mp3.model.Mp3Bitrate
import com.android.abdullah.voicerecorder.mp3.model.Mp3ChannelMode
import com.android.abdullah.voicerecorder.mp3.model.Mp3SampleRate
import com.android.abdullah.voicerecorder.mp3.model.RecordingAudioFormat
import com.android.abdullah.voicerecorder.mp3.model.RecordingQualityConfig
import com.android.abdullah.voicerecorder.mp3.model.StorageLocation
import com.android.abdullah.voicerecorder.mp3.ui.components.formatMarkdownAsPlainText
import com.android.abdullah.voicerecorder.mp3.util.FormatUtils
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.Calendar
import kotlin.math.sin

class Mp3EncoderTest {

    @Test
    fun `default recording filename matches Recording date time format`() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 23, 14, 5, 9)
        }
        val baseName = FormatUtils.formatDefaultRecordingName(cal.time)
        assertEquals("Recording_23_11_2026_14_05_09", baseName)
    }

    @Test
    fun `quality config calculates mp3 bitrate estimate`() {
        val cfg = RecordingQualityConfig(
            bitrate = Mp3Bitrate.KBPS_192,
            sampleRate = Mp3SampleRate.HZ_44100,
            channelMode = Mp3ChannelMode.MONO
        )
        assertTrue(cfg.estimatedMbPerMinute > 1.3 && cfg.estimatedMbPerMinute < 1.5)
    }

    @Test
    fun `storage location automatically picks m4a for internal and mp3 for sd card`() {
        assertEquals(RecordingAudioFormat.M4A, RecordingAudioFormat.forStorageLocation(StorageLocation.INTERNAL))
        assertEquals(RecordingAudioFormat.MP3, RecordingAudioFormat.forStorageLocation(StorageLocation.SD_CARD))
        assertEquals("m4a", RecordingAudioFormat.M4A.extension)
        assertEquals("audio/mp4", RecordingAudioFormat.M4A.mimeType)
        assertEquals("mp3", RecordingAudioFormat.MP3.extension)
        assertEquals("audio/mpeg", RecordingAudioFormat.MP3.mimeType)
        assertEquals("My_Take", RecordingAudioFormat.stripAudioExtension("My_Take.m4a"))
        assertEquals("My_Take", RecordingAudioFormat.stripAudioExtension("My_Take.MP3"))
        assertTrue(RecordingAudioFormat.isSupportedAudioFileName("note.m4a"))
        assertTrue(RecordingAudioFormat.isSupportedAudioFileName("note.MP3"))
    }

    @Test
    fun `plain text release notes formatter removes hashes rules and markdown tokens`() {
        val raw = """
            ## Voice Recorder v2.0.1
            ---
            * Improved **Interview Mode** with `DualMic`
            * Internal Storage -> .m4a, SD Card -> .mp3

            | Mode | Format |
            | --- | --- |
            | Internal | M4A |
            | SD Card | MP3 |
        """.trimIndent()

        val formatted = formatMarkdownAsPlainText(raw)
        assertFalse(formatted.contains("##"))
        assertFalse(formatted.contains("---"))
        assertFalse(formatted.contains("**"))
        assertFalse(formatted.contains("`"))
        assertFalse(formatted.contains("|"))
        assertTrue(formatted.contains("Voice Recorder v2.0.1."))
        assertTrue(formatted.contains("- Improved Interview Mode with DualMic."))
        assertTrue(formatted.contains("Internal, M4A."))
        assertTrue(formatted.contains("SD Card, MP3."))
    }

    @Test
    fun `continuous release notes without newlines or periods get split and punctuated for TTS`() {
        val continuousEnglish =
            "Voice Recorder v2.0.3 - Added TalkBack friendly headings - Fixed long Google TTS pauses in release notes - Improved formatting for every line"
        val formattedEn = formatMarkdownAsPlainText(continuousEnglish)
        val enLines = formattedEn.lines().filter { it.isNotBlank() }
        assertTrue("Expected multiple lines, got: $formattedEn", enLines.size >= 4)
        assertTrue(enLines.all { it.endsWith(".") })

        val longCommaParagraph =
            "Added smooth playback controls with instant seeking, improved external SD card detection on older devices, refined dual microphone noise reduction filters, updated release notes formatting for screen readers"
        val formattedParagraph = formatMarkdownAsPlainText(longCommaParagraph)
        val paraLines = formattedParagraph.lines().filter { it.isNotBlank() }
        assertTrue("Expected long comma run-on text to split into multiple lines: $formattedParagraph", paraLines.size >= 2)
        assertTrue(paraLines.all { it.endsWith(".") })

        val bengaliText = "## নতুন আপডেট\n- টকব্যাক পড়ার গতি উন্নত করা হয়েছে\n- ড্যাশ এবং কমা যুক্ত লাইন সুন্দরভাবে ভাগ করা হয়েছে"
        val formattedBn = formatMarkdownAsPlainText(bengaliText)
        val bnLines = formattedBn.lines().filter { it.isNotBlank() }
        assertEquals(3, bnLines.size)
        assertTrue(bnLines.all { it.endsWith("।") })
    }

    @Test
    fun `dual mic interview mixer levels quiet speaker and detects silent secondary mic`() {
        val mixer = DualMicInterviewMixer()
        val frames = 882 // 20 ms at 44.1 kHz
        val loudPrimary = ShortArray(frames) { i ->
            (8000.0 * sin(2.0 * Math.PI * 600.0 * i / 44100.0)).toInt().toShort()
        }
        val quietSecondary = ShortArray(frames) { i ->
            (3000.0 * sin(2.0 * Math.PI * 1000.0 * i / 44100.0)).toInt().toShort()
        }
        val monoOut = ShortArray(frames)
        repeat(15) {
            val count = mixer.mixDualMic(
                primaryPcm = loudPrimary.copyOf(),
                primarySamples = frames,
                secondaryPcm = quietSecondary.copyOf(),
                secondarySamples = frames,
                outPcm = monoOut,
                outChannels = 1
            )
            assertEquals(frames, count)
        }
        assertFalse(mixer.secondaryStreamSilent)

        // Feed 30 silent secondary chunks -> HAL silence flag activates cleanly
        val silent = ShortArray(frames)
        repeat(30) {
            mixer.mixDualMic(
                primaryPcm = loudPrimary.copyOf(),
                primarySamples = frames,
                secondaryPcm = silent,
                secondarySamples = frames,
                outPcm = monoOut,
                outChannels = 1
            )
        }
        assertTrue(mixer.secondaryStreamSilent)
    }

    @Test
    fun `apk variant asset selection and manifest parsing never cross-match 64bit and 32bit`() {
        val asset64 = ParsedApkAsset(
            name = "voice-recorder-v2.0.2-64bit-release.apk",
            downloadUrl = "https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/download/v2.0.2/voice-recorder-v2.0.2-64bit-release.apk",
            sizeBytes = 12_000_000L
        )
        val asset32 = ParsedApkAsset(
            name = "voice-recorder-v2.0.2-32bit-release.apk",
            downloadUrl = "https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/download/v2.0.2/voice-recorder-v2.0.2-32bit-release.apk",
            sizeBytes = 11_000_000L
        )

        assertEquals(ApkVariant.BIT_64, GitHubUpdateRepository.detectAssetVariant(asset64.name))
        assertEquals(ApkVariant.BIT_32, GitHubUpdateRepository.detectAssetVariant(asset32.name))

        assertEquals(
            asset64,
            GitHubUpdateRepository.selectBestApkAsset(listOf(asset32, asset64), ApkVariant.BIT_64)
        )
        assertEquals(
            asset32,
            GitHubUpdateRepository.selectBestApkAsset(listOf(asset32, asset64), ApkVariant.BIT_32)
        )
        // Only 32bit asset available for a 64bit build -> must return null instead of mismatching
        assertNull(
            GitHubUpdateRepository.selectBestApkAsset(listOf(asset32), ApkVariant.BIT_64)
        )
        assertNull(
            GitHubUpdateRepository.selectBestApkAsset(listOf(asset64), ApkVariant.BIT_32)
        )

        assertEquals(
            ApkVariant.BIT_64,
            GitHubUpdateRepository.resolveApkVariant(
                assetMarker = "64bit",
                bundledAbis = setOf("armeabi-v7a"),
                processIs64Bit = false
            )
        )
        assertEquals(
            ApkVariant.BIT_32,
            GitHubUpdateRepository.resolveApkVariant(
                assetMarker = null,
                bundledAbis = setOf("armeabi-v7a", "x86"),
                processIs64Bit = false
            )
        )
    }

    @Test
    fun `encode sine wave pcm16 produces valid mp3 frames when native lib is loaded`() {
        assumeTrue(
            "Native libffmpeg.so is built for Android ABIs (not host glibc JVM)",
            FfmpegMp3Native.isLoaded
        )

        val sampleRate = 44100
        val encoder = Mp3Encoder(
            sampleRateHz = sampleRate,
            channels = 1,
            bitrateKbps = 128
        )

        val pcm = ShortArray(4410) { i ->
            val angle = 2.0 * Math.PI * 440.0 * i / sampleRate
            (sin(angle) * 16000.0).toInt().toShort()
        }
        val mp3Buffer = ByteArray(16384)
        var totalBytes = 0

        val encoded = encoder.encodePcm16(pcm, pcm.size, mp3Buffer)
        assertTrue("Expected encoded MP3 bytes >= 0", encoded >= 0)
        totalBytes += encoded

        val flushed = encoder.flush(mp3Buffer)
        assertTrue("Expected flushed MP3 bytes >= 0", flushed >= 0)
        totalBytes += flushed

        encoder.close()
        assertTrue("Expected non-empty MP3 output, got $totalBytes", totalBytes > 100)
    }
}

