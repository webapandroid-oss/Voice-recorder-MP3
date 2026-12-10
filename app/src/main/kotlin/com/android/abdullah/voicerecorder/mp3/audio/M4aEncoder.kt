package com.android.abdullah.voicerecorder.mp3.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import androidx.annotation.RequiresApi
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Real-time streaming AAC-LC (.m4a) encoder backed by Android's platform MediaCodec & MediaMuxer.
 * Uses sample-frame-derived presentation timestamps so pausing/resuming creates zero silent gaps.
 */
class M4aEncoder private constructor(
    private val sampleRateHz: Int,
    private val channels: Int,
    bitrateKbps: Int,
    private val muxer: MediaMuxer
) {
    private val codec: MediaCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    private val bufferInfo = MediaCodec.BufferInfo()

    private var trackIndex = -1
    private var muxerStarted = false
    private var isClosed = false
    private var totalInputFrames = 0L

    @Volatile
    var totalBytesEncoded: Long = 0L
        private set

    init {
        configureCodec(bitrateKbps)
        codec.start()
    }

    private fun configureCodec(requestedBitrateKbps: Int) {
        val targetBitrate = (requestedBitrateKbps.coerceAtLeast(32) * 1000)
        val maxInputBytes = ((sampleRateHz / 25) * channels * 2).coerceAtLeast(16384)

        fun buildFormat(bitrateBps: Int): MediaFormat =
            MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                sampleRateHz,
                channels
            ).apply {
                setInteger(
                    MediaFormat.KEY_AAC_PROFILE,
                    MediaCodecInfo.CodecProfileLevel.AACObjectLC
                )
                setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, maxInputBytes)
            }

        try {
            codec.configure(buildFormat(targetBitrate), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        } catch (firstErr: Exception) {
            // Some OEM AAC encoders cap maximum bitrate at lower sample rates (e.g. 8 kHz / 16 kHz)
            val fallbackBitrate = minOf(targetBitrate, sampleRateHz * channels * 4)
                .coerceIn(32_000, 320_000)
            if (fallbackBitrate != targetBitrate) {
                runCatching { codec.reset() }
                codec.configure(buildFormat(fallbackBitrate), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            } else {
                throw firstErr
            }
        }
    }

    fun encodePcm16(pcmSamples: ShortArray, sampleCount: Int): Int {
        if (isClosed || sampleCount <= 0) return 0

        var sampleOffset = 0
        val bytesBefore = totalBytesEncoded

        while (sampleOffset < sampleCount) {
            val inIdx = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
            if (inIdx >= 0) {
                val inputBuf: ByteBuffer = codec.getInputBuffer(inIdx) ?: continue
                inputBuf.clear()
                inputBuf.order(ByteOrder.LITTLE_ENDIAN)

                val maxSamplesForBuf = (inputBuf.remaining() / 2)
                    .let { raw -> raw - (raw % channels) }
                    .coerceAtLeast(channels)
                val samplesToWrite = minOf(sampleCount - sampleOffset, maxSamplesForBuf)

                for (i in 0 until samplesToWrite) {
                    inputBuf.putShort(pcmSamples[sampleOffset + i])
                }

                val byteLen = samplesToWrite * 2
                val framesInSlice = samplesToWrite / channels
                val ptsUs = (totalInputFrames * 1_000_000L) / sampleRateHz
                totalInputFrames += framesInSlice
                sampleOffset += samplesToWrite

                codec.queueInputBuffer(inIdx, 0, byteLen, ptsUs, 0)
            }
            drainOutput(endOfStream = false)
        }

        return (totalBytesEncoded - bytesBefore).toInt().coerceAtLeast(0)
    }

    fun flush(): Int {
        if (isClosed) return 0
        val bytesBefore = totalBytesEncoded

        // Queue EOS frame (retry briefly if all input buffers are currently busy)
        var eosQueued = false
        for (attempt in 0 until 20) {
            val inIdx = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
            if (inIdx >= 0) {
                val ptsUs = (totalInputFrames * 1_000_000L) / sampleRateHz
                codec.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                eosQueued = true
                break
            }
            drainOutput(endOfStream = false)
        }

        if (eosQueued) {
            drainOutput(endOfStream = true)
        }
        return (totalBytesEncoded - bytesBefore).toInt().coerceAtLeast(0)
    }

    private fun drainOutput(endOfStream: Boolean) {
        var safetyIterations = 0
        while (true) {
            val outIdx = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) CODEC_TIMEOUT_US else 0L)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                    safetyIterations++
                    if (safetyIterations > 40) break
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }
                outIdx >= 0 -> {
                    val outputBuf = codec.getOutputBuffer(outIdx)
                    val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (!isCodecConfig && bufferInfo.size > 0 && outputBuf != null) {
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        outputBuf.position(bufferInfo.offset)
                        outputBuf.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, outputBuf, bufferInfo)
                        totalBytesEncoded += bufferInfo.size
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }

    fun close() {
        if (isClosed) return
        isClosed = true
        runCatching { codec.stop() }
        runCatching { codec.release() }
        if (muxerStarted) {
            runCatching { muxer.stop() }
            muxerStarted = false
        }
        runCatching { muxer.release() }
    }

    companion object {
        private const val CODEC_TIMEOUT_US = 10_000L

        fun createForFilePath(
            outputPath: String,
            sampleRateHz: Int,
            channels: Int,
            bitrateKbps: Int
        ): M4aEncoder {
            val muxer = MediaMuxer(outputPath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            return try {
                M4aEncoder(sampleRateHz, channels, bitrateKbps, muxer)
            } catch (t: Throwable) {
                runCatching { muxer.release() }
                throw t
            }
        }

        @RequiresApi(Build.VERSION_CODES.O)
        fun createForFileDescriptor(
            fd: FileDescriptor,
            sampleRateHz: Int,
            channels: Int,
            bitrateKbps: Int
        ): M4aEncoder {
            val muxer = MediaMuxer(fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            return try {
                M4aEncoder(sampleRateHz, channels, bitrateKbps, muxer)
            } catch (t: Throwable) {
                runCatching { muxer.release() }
                throw t
            }
        }
    }
}
