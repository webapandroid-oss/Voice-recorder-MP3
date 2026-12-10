package com.android.abdullah.voicerecorder.mp3.service

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Process
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import androidx.core.app.NotificationCompat
import com.android.abdullah.voicerecorder.mp3.MainActivity
import com.android.abdullah.voicerecorder.mp3.R
import com.android.abdullah.voicerecorder.mp3.audio.AudioHardwareHelper
import com.android.abdullah.voicerecorder.mp3.audio.AudioPreProcessor
import com.android.abdullah.voicerecorder.mp3.audio.DualMicInterviewMixer
import com.android.abdullah.voicerecorder.mp3.audio.M4aEncoder
import com.android.abdullah.voicerecorder.mp3.audio.Mp3Encoder
import com.android.abdullah.voicerecorder.mp3.data.DirectRecordingTarget
import com.android.abdullah.voicerecorder.mp3.data.RecordingsRepository
import com.android.abdullah.voicerecorder.mp3.data.SavedRecordingResult
import com.android.abdullah.voicerecorder.mp3.model.RecorderStatus
import com.android.abdullah.voicerecorder.mp3.model.RecordingAudioFormat
import com.android.abdullah.voicerecorder.mp3.model.RecordingAudioSettings
import com.android.abdullah.voicerecorder.mp3.model.RecordingMicMode
import com.android.abdullah.voicerecorder.mp3.model.RecordingQualityConfig
import com.android.abdullah.voicerecorder.mp3.model.StorageLocation
import com.android.abdullah.voicerecorder.mp3.util.FormatUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedOutputStream
import java.util.Date
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.log10
import kotlin.math.sqrt

data class LiveRecordingState(
    val status: RecorderStatus = RecorderStatus.IDLE,
    val elapsedMs: Long = 0L,
    val encodedBytes: Long = 0L,
    val currentLevelDb: Float = -60f,
    val amplitudes: List<Float> = emptyList(),
    val activeFileName: String? = null,
    val isPausedByTalkBack: Boolean = false,
    val audioFormat: RecordingAudioFormat = RecordingAudioFormat.M4A
)

sealed interface RecordingEvent {
    data class Saved(val result: SavedRecordingResult) : RecordingEvent
    data object Discarded : RecordingEvent
    data class Error(val message: String) : RecordingEvent
}

/**
 * Deterministic controller distinguishing user manual pause from TalkBack auto-pause so
 * TalkBack stopping never overrides a manual pause.
 */
internal class TalkBackPauseCoordinator(
    private val onApplyPause: (pausedByTalkBack: Boolean) -> Unit,
    private val onApplyResume: () -> Unit
) {
    private val lock = Any()
    var isRecordingActive: Boolean = false
        private set
    var isManuallyPaused: Boolean = false
        private set
    var isAutoPausedByTalkBack: Boolean = false
        private set
    var pauseOnTalkBackEnabled: Boolean = true
        private set

    fun startSession(pauseOnTalkBack: Boolean) {
        synchronized(lock) {
            isRecordingActive = true
            isManuallyPaused = false
            isAutoPausedByTalkBack = false
            pauseOnTalkBackEnabled = pauseOnTalkBack
        }
    }

    fun endSession() {
        synchronized(lock) {
            isRecordingActive = false
            isManuallyPaused = false
            isAutoPausedByTalkBack = false
        }
    }

    fun setPauseOnTalkBackEnabled(enabled: Boolean): Boolean {
        var shouldResume = false
        synchronized(lock) {
            pauseOnTalkBackEnabled = enabled
            if (!enabled && isRecordingActive && isAutoPausedByTalkBack && !isManuallyPaused) {
                isAutoPausedByTalkBack = false
                shouldResume = true
            }
        }
        if (shouldResume) {
            onApplyResume()
        }
        return shouldResume
    }

    fun manualPause(): Boolean {
        var changed = false
        synchronized(lock) {
            if (!isRecordingActive) return false
            if (!isManuallyPaused) {
                changed = !isAutoPausedByTalkBack
                isManuallyPaused = true
                isAutoPausedByTalkBack = false
            }
        }
        onApplyPause(false)
        return changed
    }

    fun manualResume(): Boolean {
        var shouldResume = false
        synchronized(lock) {
            if (!isRecordingActive) return false
            if (isManuallyPaused || isAutoPausedByTalkBack) {
                isManuallyPaused = false
                isAutoPausedByTalkBack = false
                shouldResume = true
            }
        }
        if (shouldResume) {
            onApplyResume()
        }
        return shouldResume
    }

    fun onTalkBackSpeakingStarted(): Boolean {
        var shouldPause = false
        synchronized(lock) {
            if (isRecordingActive && pauseOnTalkBackEnabled && !isManuallyPaused && !isAutoPausedByTalkBack) {
                isAutoPausedByTalkBack = true
                shouldPause = true
            }
        }
        if (shouldPause) {
            onApplyPause(true)
        }
        return shouldPause
    }

    fun onTalkBackSpeakingStopped(): Boolean {
        var shouldResume = false
        synchronized(lock) {
            if (isRecordingActive && pauseOnTalkBackEnabled && isAutoPausedByTalkBack && !isManuallyPaused) {
                isAutoPausedByTalkBack = false
                shouldResume = true
            }
        }
        if (shouldResume) {
            onApplyResume()
        }
        return shouldResume
    }
}

internal fun isTalkBackAudioPlayback(
    usage: Int,
    contentType: Int,
    accessibilityActive: Boolean
): Boolean {
    if (usage == AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY) return true
    if (!accessibilityActive) return false
    if (usage == AudioAttributes.USAGE_ASSISTANCE_SONIFICATION ||
        usage == AudioAttributes.USAGE_ASSISTANT
    ) {
        return true
    }
    if (contentType == AudioAttributes.CONTENT_TYPE_SONIFICATION &&
        (usage == AudioAttributes.USAGE_MEDIA ||
            usage == AudioAttributes.USAGE_UNKNOWN ||
            usage == AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE ||
            usage == AudioAttributes.USAGE_NOTIFICATION_EVENT)
    ) {
        return true
    }
    if (contentType == AudioAttributes.CONTENT_TYPE_SPEECH &&
        (usage == AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE ||
            usage == AudioAttributes.USAGE_UNKNOWN)
    ) {
        return true
    }
    return false
}

/**
 * Thread-safe short pre-encode PCM lookahead queue (~140 ms) that lets TalkBack earcons
 * and speech attacks be discarded retroactively before they ever reach the MP3 encoder.
 */
internal class PcmLookaheadBuffer(
    private var maxBufferedChunks: Int
) {
    private val lock = Any()
    private val chunks = ArrayDeque<ShortArray>()
    private var generation = 0L

    fun currentGeneration(): Long = synchronized(lock) { generation }

    fun setMaxBufferedChunks(maxChunks: Int): List<ShortArray> {
        synchronized(lock) {
            maxBufferedChunks = maxChunks.coerceAtLeast(0)
            if (chunks.size <= maxBufferedChunks) return emptyList()
            val excess = mutableListOf<ShortArray>()
            while (chunks.size > maxBufferedChunks) {
                excess.add(chunks.removeFirst())
            }
            return excess
        }
    }

    fun pushOrEmit(
        pcmSamples: ShortArray,
        sampleCount: Int,
        expectedGeneration: Long
    ): ShortArray? {
        if (sampleCount <= 0) return null
        synchronized(lock) {
            if (expectedGeneration != generation) return null
            val copy = pcmSamples.copyOf(sampleCount)
            if (maxBufferedChunks <= 0) {
                return copy
            }
            chunks.addLast(copy)
            return if (chunks.size > maxBufferedChunks) {
                chunks.removeFirst()
            } else {
                null
            }
        }
    }

    fun clearAndBumpGeneration(): Int {
        synchronized(lock) {
            val dropped = chunks.size
            chunks.clear()
            generation++
            return dropped
        }
    }

    fun drainAll(): List<ShortArray> {
        synchronized(lock) {
            if (chunks.isEmpty()) return emptyList()
            val all = chunks.toList()
            chunks.clear()
            return all
        }
    }
}

class Mp3RecordingService : Service() {

    inner class LocalBinder : Binder() {
        fun getService(): Mp3RecordingService = this@Mp3RecordingService
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(LiveRecordingState())
    val state: StateFlow<LiveRecordingState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<RecordingEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<RecordingEvent> = _events.asSharedFlow()

    private lateinit var repository: RecordingsRepository

    @Volatile
    private var isCapturing = false

    @Volatile
    private var isPaused = false

    @Volatile
    private var shouldDiscard = false

    @Volatile
    private var activeAudioSettings = RecordingAudioSettings()

    @Volatile
    private var activePreProcessor: AudioPreProcessor? = null

    @Volatile
    private var activeLookaheadBuffer: PcmLookaheadBuffer? = null

    @Volatile
    private var postResumeSkipChunks = 0

    @Volatile
    private var manualFlushRequested = false

    @Volatile
    private var stoppedWhilePaused = false

    @Volatile
    private var cachedAccessibilityFeedbackActive = false

    @Volatile
    private var lastAccessibilityCheckMs = 0L

    private val talkBackStateLock = Any()

    @Volatile
    private var lastTalkBackAudioSeenMs = 0L

    private var recordingJob: Job? = null
    private var timerJob: Job? = null

    @Volatile
    private var talkBackResumeDebounceJob: Job? = null
    private var talkBackSafetyPollJob: Job? = null
    private var currentTarget: DirectRecordingTarget? = null

    private var accumulatedElapsedMs = 0L
    private var lastSegmentStartClockMs = 0L

    private var audioPlaybackCallback: Any? = null
    private var playbackMonitorThread: HandlerThread? = null

    private val talkBackCoordinator = TalkBackPauseCoordinator(
        onApplyPause = { pausedByTalkBack ->
            applyPauseTransition(pausedByTalkBack = pausedByTalkBack)
        },
        onApplyResume = {
            applyResumeTransition()
        }
    )

    override fun onCreate() {
        super.onCreate()
        repository = RecordingsRepository(applicationContext)
        ensureNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> pauseRecording()
            ACTION_RESUME -> resumeRecording()
            ACTION_STOP -> stopAndSaveRecording()
            ACTION_DISCARD -> discardRecording()
        }
        return START_NOT_STICKY
    }

    fun updateAudioProcessingSettings(settings: RecordingAudioSettings) {
        activeAudioSettings = settings
        activePreProcessor?.updateEnabled(
            noiseReductionEnabled = settings.noiseReductionEnabled,
            noiseCancellingEnabled = settings.noiseCancellingEnabled
        )
        if (!settings.pauseOnTalkBackSpeech) {
            talkBackResumeDebounceJob?.cancel()
        }
        talkBackCoordinator.setPauseOnTalkBackEnabled(settings.pauseOnTalkBackSpeech)
    }

    @SuppressLint("MissingPermission")
    fun startRecording(
        config: RecordingQualityConfig,
        customTitle: String?,
        storageLocation: StorageLocation = StorageLocation.INTERNAL,
        sdCardTreeUri: String? = null,
        audioSettings: RecordingAudioSettings = RecordingAudioSettings()
    ) {
        if (_state.value.status != RecorderStatus.IDLE) return

        val captureDate = Date()
        val cleanedCustomTitle = customTitle?.trim()?.takeIf { it.isNotEmpty() }
        val audioFormat = RecordingAudioFormat.forStorageLocation(storageLocation)
        val previewFileName =
            "${repository.buildBaseRecordingName(cleanedCustomTitle, captureDate)}.${audioFormat.extension}"

        activeAudioSettings = audioSettings
        currentTarget = null
        accumulatedElapsedMs = 0L
        lastSegmentStartClockMs = SystemClock.elapsedRealtime()
        isCapturing = true
        isPaused = false
        shouldDiscard = false
        postResumeSkipChunks = 0
        manualFlushRequested = false
        stoppedWhilePaused = false
        lastTalkBackAudioSeenMs = 0L
        lastAccessibilityCheckMs = 0L
        synchronized(talkBackStateLock) {
            talkBackResumeDebounceJob?.cancel()
            talkBackResumeDebounceJob = null
        }
        talkBackSafetyPollJob?.cancel()
        talkBackSafetyPollJob = null
        talkBackCoordinator.startSession(pauseOnTalkBack = audioSettings.pauseOnTalkBackSpeech)

        _state.value = LiveRecordingState(
            status = RecorderStatus.RECORDING,
            elapsedMs = 0L,
            encodedBytes = 0L,
            currentLevelDb = -60f,
            amplitudes = emptyList(),
            activeFileName = previewFileName,
            isPausedByTalkBack = false,
            audioFormat = audioFormat
        )

        startForegroundCompat(
            buildNotification(
                paused = false,
                pausedByTalkBack = false,
                elapsedMs = 0L,
                fileName = previewFileName
            )
        )
        registerTalkBackPlaybackMonitor()
        startTimerLoop()

        recordingJob = serviceScope.launch(Dispatchers.IO) {
            val targetResult = repository.createDirectRecordingTarget(
                customTitle = cleanedCustomTitle,
                storageLocation = storageLocation,
                sdCardTreeUri = sdCardTreeUri,
                timestampDate = captureDate
            )
            val target = targetResult.getOrElse { err ->
                _events.tryEmit(RecordingEvent.Error(err.message ?: "Could not create recording file"))
                resetToIdleAndStopForeground()
                return@launch
            }

            if (!isCapturing) {
                target.discardAndDelete()
                _events.tryEmit(RecordingEvent.Discarded)
                resetToIdleAndStopForeground()
                return@launch
            }

            currentTarget = target
            if (target.fileName != previewFileName) {
                _state.update { it.copy(activeFileName = target.fileName, audioFormat = target.audioFormat) }
            }

            runCaptureAndEncode(
                target = target,
                config = config,
                initialAudioSettings = audioSettings,
                discardOnFinish = { shouldDiscard }
            )
        }
    }

    fun pauseRecording() {
        val currentStatus = _state.value.status
        if (currentStatus != RecorderStatus.RECORDING &&
            !(currentStatus == RecorderStatus.PAUSED && talkBackCoordinator.isAutoPausedByTalkBack)
        ) {
            return
        }
        talkBackResumeDebounceJob?.cancel()
        talkBackCoordinator.manualPause()
    }

    fun resumeRecording() {
        if (_state.value.status != RecorderStatus.PAUSED) return
        talkBackResumeDebounceJob?.cancel()
        talkBackCoordinator.manualResume()
    }

    fun stopAndSaveRecording() {
        val currentStatus = _state.value.status
        if (currentStatus != RecorderStatus.RECORDING && currentStatus != RecorderStatus.PAUSED) return

        shouldDiscard = false
        val wasPaused = isPaused || talkBackCoordinator.isAutoPausedByTalkBack || talkBackCoordinator.isManuallyPaused
        stoppedWhilePaused = wasPaused
        if (currentStatus == RecorderStatus.RECORDING && !isPaused) {
            accumulatedElapsedMs += SystemClock.elapsedRealtime() - lastSegmentStartClockMs
        }
        // Keep isPaused = true when stopping while paused so no trailing TalkBack chunk slips in
        if (wasPaused) {
            isPaused = true
            activeLookaheadBuffer?.clearAndBumpGeneration()
        }
        isCapturing = false
        synchronized(talkBackStateLock) {
            talkBackResumeDebounceJob?.cancel()
            talkBackResumeDebounceJob = null
        }
        talkBackSafetyPollJob?.cancel()
        talkBackSafetyPollJob = null
        talkBackCoordinator.endSession()
        timerJob?.cancel()
        _state.update {
            it.copy(
                status = RecorderStatus.FINALIZING,
                elapsedMs = accumulatedElapsedMs,
                isPausedByTalkBack = false
            )
        }
    }

    fun discardRecording() {
        val currentStatus = _state.value.status
        if (currentStatus != RecorderStatus.RECORDING && currentStatus != RecorderStatus.PAUSED) return

        shouldDiscard = true
        stoppedWhilePaused = true
        isPaused = true
        activeLookaheadBuffer?.clearAndBumpGeneration()
        isCapturing = false
        synchronized(talkBackStateLock) {
            talkBackResumeDebounceJob?.cancel()
            talkBackResumeDebounceJob = null
        }
        talkBackSafetyPollJob?.cancel()
        talkBackSafetyPollJob = null
        talkBackCoordinator.endSession()
        timerJob?.cancel()
        _state.update { it.copy(status = RecorderStatus.FINALIZING, isPausedByTalkBack = false) }
    }

    private fun applyPauseTransition(pausedByTalkBack: Boolean) {
        val currentStatus = _state.value.status
        if (currentStatus == RecorderStatus.IDLE || currentStatus == RecorderStatus.FINALIZING) return
        if (currentStatus == RecorderStatus.RECORDING && !isPaused) {
            accumulatedElapsedMs += SystemClock.elapsedRealtime() - lastSegmentStartClockMs
        }
        isPaused = true
        if (pausedByTalkBack) {
            activeLookaheadBuffer?.clearAndBumpGeneration()
            postResumeSkipChunks = 0
        } else {
            manualFlushRequested = true
        }
        _state.update {
            it.copy(
                status = RecorderStatus.PAUSED,
                elapsedMs = accumulatedElapsedMs,
                currentLevelDb = -60f,
                isPausedByTalkBack = pausedByTalkBack
            )
        }
        serviceScope.launch {
            updateNotification(paused = true, pausedByTalkBack = pausedByTalkBack)
        }
    }

    private fun applyResumeTransition() {
        if (_state.value.status != RecorderStatus.PAUSED) return
        if (_state.value.isPausedByTalkBack) {
            activeLookaheadBuffer?.clearAndBumpGeneration()
            postResumeSkipChunks = POST_RESUME_SKIP_CHUNKS
        }
        isPaused = false
        lastSegmentStartClockMs = SystemClock.elapsedRealtime()
        _state.update {
            it.copy(
                status = RecorderStatus.RECORDING,
                isPausedByTalkBack = false
            )
        }
        serviceScope.launch {
            updateNotification(paused = false, pausedByTalkBack = false)
        }
    }

    private fun isAccessibilityFeedbackActive(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - lastAccessibilityCheckMs < 400L) {
            return cachedAccessibilityFeedbackActive
        }
        val active = runCatching {
            val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                ?: return@runCatching false
            if (!am.isEnabled) return@runCatching false
            am.isTouchExplorationEnabled ||
                am.getEnabledAccessibilityServiceList(
                    AccessibilityServiceInfo.FEEDBACK_SPOKEN or AccessibilityServiceInfo.FEEDBACK_AUDIBLE
                ).isNotEmpty()
        }.getOrDefault(false)
        cachedAccessibilityFeedbackActive = active
        lastAccessibilityCheckMs = now
        return active
    }

    private fun hasTalkBackPlayback(configs: List<AudioPlaybackConfiguration>): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || configs.isEmpty()) return false
        val accessibilityActive = isAccessibilityFeedbackActive()
        return configs.any { cfg ->
            val attrs = cfg.audioAttributes
            isTalkBackAudioPlayback(
                usage = attrs.usage,
                contentType = attrs.contentType,
                accessibilityActive = accessibilityActive
            )
        }
    }

    private fun isTalkBackAudioCurrentlyPlaying(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching {
            hasTalkBackPlayback(audioManager.activePlaybackConfigurations)
        }.getOrDefault(false)
    }

    private fun handleTalkBackPlaybackConfigs(configs: List<AudioPlaybackConfiguration>) {
        if (!isCapturing || !activeAudioSettings.pauseOnTalkBackSpeech) return
        val talkBackPlaying = hasTalkBackPlayback(configs)

        if (talkBackPlaying) {
            synchronized(talkBackStateLock) {
                lastTalkBackAudioSeenMs = SystemClock.elapsedRealtime()
                talkBackResumeDebounceJob?.cancel()
                talkBackResumeDebounceJob = null
            }
            talkBackCoordinator.onTalkBackSpeakingStarted()
        } else if (talkBackCoordinator.isAutoPausedByTalkBack && !talkBackCoordinator.isManuallyPaused) {
            synchronized(talkBackStateLock) {
                if (talkBackResumeDebounceJob?.isActive != true) {
                    talkBackResumeDebounceJob = serviceScope.launch {
                        while (isActive && isCapturing && activeAudioSettings.pauseOnTalkBackSpeech) {
                            val elapsedSinceLastAudio =
                                SystemClock.elapsedRealtime() - lastTalkBackAudioSeenMs
                            val remainingMs = TALKBACK_RESUME_DEBOUNCE_MS - elapsedSinceLastAudio
                            if (remainingMs > 0L) {
                                delay(remainingMs)
                            } else {
                                break
                            }
                        }
                        val canResume = isCapturing &&
                            activeAudioSettings.pauseOnTalkBackSpeech &&
                            !isTalkBackAudioCurrentlyPlaying() &&
                            (SystemClock.elapsedRealtime() - lastTalkBackAudioSeenMs >= TALKBACK_RESUME_DEBOUNCE_MS)
                        if (canResume) {
                            talkBackCoordinator.onTalkBackSpeakingStopped()
                        }
                        synchronized(talkBackStateLock) {
                            talkBackResumeDebounceJob = null
                        }
                    }
                }
            }
        }
    }

    private fun registerTalkBackPlaybackMonitor() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        unregisterTalkBackPlaybackMonitor()

        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val monitorThread = HandlerThread(
            "TalkBackPlaybackMonitor",
            Process.THREAD_PRIORITY_URGENT_AUDIO
        ).apply { start() }
        playbackMonitorThread = monitorThread

        val callback = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
                handleTalkBackPlaybackConfigs(configs.orEmpty())
            }
        }
        audioPlaybackCallback = callback
        audioManager.registerAudioPlaybackCallback(callback, Handler(monitorThread.looper))

        runCatching {
            val activeNow = audioManager.activePlaybackConfigurations
            if (activeNow.isNotEmpty()) {
                handleTalkBackPlaybackConfigs(activeNow)
            }
        }

        // Continuous 25 ms active-playback poll catches ultra-short SoundPool earcons and ensures reliable resume
        talkBackSafetyPollJob = serviceScope.launch(Dispatchers.Default) {
            while (isActive && isCapturing) {
                if (activeAudioSettings.pauseOnTalkBackSpeech) {
                    runCatching {
                        handleTalkBackPlaybackConfigs(audioManager.activePlaybackConfigurations)
                    }
                }
                delay(TALKBACK_SAFETY_POLL_MS)
            }
        }
    }

    private fun unregisterTalkBackPlaybackMonitor() {
        talkBackSafetyPollJob?.cancel()
        talkBackSafetyPollJob = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val callback = audioPlaybackCallback as? AudioManager.AudioPlaybackCallback
            audioPlaybackCallback = null
            if (callback != null) {
                val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                runCatching {
                    audioManager?.unregisterAudioPlaybackCallback(callback)
                }
            }
        }
        playbackMonitorThread?.quitSafely()
        playbackMonitorThread = null
    }

    @SuppressLint("MissingPermission")
    private suspend fun runCaptureAndEncode(
        target: DirectRecordingTarget,
        config: RecordingQualityConfig,
        initialAudioSettings: RecordingAudioSettings,
        discardOnFinish: () -> Boolean
    ) {
        val sampleRate = config.sampleRate.hz
        val outChannels = config.channelMode.channels
        val micPair = AudioHardwareHelper.selectInterviewMicPair(applicationContext)
        val useInterviewMode = initialAudioSettings.micMode == RecordingMicMode.INTERVIEW &&
            AudioHardwareHelper.hasMultipleBuiltInMicrophones(applicationContext)

        val preProcessor = AudioPreProcessor()
        activePreProcessor = preProcessor

        var primaryRecord: AudioRecord? = null
        var secondaryRecord: AudioRecord? = null
        var primaryReaderJob: Job? = null
        var secondaryReaderJob: Job? = null
        var isDualConcurrentCapture = false
        var captureChannels = outChannels
        var mp3Encoder: Mp3Encoder? = null
        var m4aEncoder: M4aEncoder? = null
        var outputStream: BufferedOutputStream? = null
        var totalBytesWritten = 0L
        var lastUiUpdateMs = 0L
        val amplitudeWindow = ArrayDeque<Float>(64)

        try {
            if (useInterviewMode && micPair != null) {
                val (micA, micB) = micPair
                val minMonoBytes = AudioRecord.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minMonoBytes > 0) {
                    val monoBufBytes = (minMonoBytes * 2).coerceAtLeast(4096)
                    val sourcePairs = listOf(
                        MediaRecorder.AudioSource.MIC to MediaRecorder.AudioSource.MIC,
                        MediaRecorder.AudioSource.MIC to MediaRecorder.AudioSource.CAMCORDER
                    )
                    for ((src1, src2) in sourcePairs) {
                        val rec1 = runCatching {
                            AudioRecord(
                                src1,
                                sampleRate,
                                AudioFormat.CHANNEL_IN_MONO,
                                AudioFormat.ENCODING_PCM_16BIT,
                                monoBufBytes
                            ).apply {
                                setPreferredDevice(micA)
                            }
                        }.getOrNull()

                        val rec2 = runCatching {
                            AudioRecord(
                                src2,
                                sampleRate,
                                AudioFormat.CHANNEL_IN_MONO,
                                AudioFormat.ENCODING_PCM_16BIT,
                                monoBufBytes
                            ).apply {
                                setPreferredDevice(micB)
                            }
                        }.getOrNull()

                        if (rec1 != null && rec1.state == AudioRecord.STATE_INITIALIZED &&
                            rec2 != null && rec2.state == AudioRecord.STATE_INITIALIZED
                        ) {
                            val startedBoth = runCatching {
                                rec1.startRecording()
                                rec2.startRecording()
                                rec1.recordingState == AudioRecord.RECORDSTATE_RECORDING &&
                                    rec2.recordingState == AudioRecord.RECORDSTATE_RECORDING
                            }.getOrDefault(false)

                            if (startedBoth) {
                                primaryRecord = rec1
                                secondaryRecord = rec2
                                isDualConcurrentCapture = true
                                captureChannels = outChannels
                                break
                            } else {
                                runCatching { rec1.stop() }
                                runCatching { rec1.release() }
                                runCatching { rec2.stop() }
                                runCatching { rec2.release() }
                            }
                        } else {
                            runCatching { rec1?.release() }
                            runCatching { rec2?.release() }
                        }
                    }
                }
            }

            if (!isDualConcurrentCapture) {
                val desiredCaptureChannels = if (useInterviewMode) 2 else outChannels
                val desiredChannelMask = if (desiredCaptureChannels == 1) {
                    AudioFormat.CHANNEL_IN_MONO
                } else {
                    AudioFormat.CHANNEL_IN_STEREO
                }
                val minBuf = AudioRecord.getMinBufferSize(
                    sampleRate,
                    desiredChannelMask,
                    AudioFormat.ENCODING_PCM_16BIT
                )

                val preferredSources = if (useInterviewMode) {
                    listOf(
                        MediaRecorder.AudioSource.CAMCORDER,
                        MediaRecorder.AudioSource.UNPROCESSED,
                        MediaRecorder.AudioSource.MIC
                    )
                } else {
                    listOf(MediaRecorder.AudioSource.MIC)
                }

                if (minBuf > 0) {
                    val bufBytes = (minBuf * 2).coerceAtLeast(4096)
                    for (source in preferredSources) {
                        val candidate = runCatching {
                            AudioRecord(
                                source,
                                sampleRate,
                                desiredChannelMask,
                                AudioFormat.ENCODING_PCM_16BIT,
                                bufBytes
                            )
                        }.getOrNull()
                        if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                            primaryRecord = candidate
                            captureChannels = desiredCaptureChannels
                            break
                        } else {
                            runCatching { candidate?.release() }
                        }
                    }
                }

                // Fallback to mono MIC if stereo camcorder wasn't supported by HAL
                if (primaryRecord == null && desiredCaptureChannels != 1) {
                    val minMono = AudioRecord.getMinBufferSize(
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    )
                    if (minMono > 0) {
                        val bufBytes = (minMono * 2).coerceAtLeast(4096)
                        val fallback = runCatching {
                            AudioRecord(
                                MediaRecorder.AudioSource.MIC,
                                sampleRate,
                                AudioFormat.CHANNEL_IN_MONO,
                                AudioFormat.ENCODING_PCM_16BIT,
                                bufBytes
                            )
                        }.getOrNull()
                        if (fallback != null && fallback.state == AudioRecord.STATE_INITIALIZED) {
                            primaryRecord = fallback
                            captureChannels = 1
                        } else {
                            runCatching { fallback?.release() }
                        }
                    }
                }

                val activeRecord = primaryRecord
                if (activeRecord == null || activeRecord.state != AudioRecord.STATE_INITIALIZED) {
                    finishWithError(
                        "Device microphone does not support ${sampleRate}Hz ${config.channelMode.label}",
                        target
                    )
                    return
                }
                activeRecord.startRecording()
            }

            primaryRecord?.let { rec ->
                preProcessor.attachToAudioSession(
                    audioSessionId = rec.audioSessionId,
                    noiseReductionEnabled = activeAudioSettings.noiseReductionEnabled,
                    noiseCancellingEnabled = activeAudioSettings.noiseCancellingEnabled,
                    isInterviewMode = useInterviewMode
                )
            }
            secondaryRecord?.let { rec ->
                preProcessor.attachToAudioSession(
                    audioSessionId = rec.audioSessionId,
                    noiseReductionEnabled = activeAudioSettings.noiseReductionEnabled,
                    noiseCancellingEnabled = activeAudioSettings.noiseCancellingEnabled,
                    isInterviewMode = useInterviewMode
                )
            }

            val isM4aTarget = target.audioFormat == RecordingAudioFormat.M4A
            val encodePcmBuf = ShortArray(((sampleRate / 50).coerceAtLeast(160)) * outChannels)
            val mp3Buffer = if (isM4aTarget) ByteArray(0) else ByteArray((7200 + encodePcmBuf.size * 1.25).toInt())

            if (isM4aTarget) {
                m4aEncoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val descriptor = target.openSeekableFileDescriptor()
                        ?: throw IllegalStateException("Unable to open M4A descriptor for ${target.fileName}")
                    M4aEncoder.createForFileDescriptor(
                        fd = descriptor.fileDescriptor,
                        sampleRateHz = sampleRate,
                        channels = outChannels,
                        bitrateKbps = config.bitrate.kbps
                    )
                } else {
                    val filePath = target.directFilePath
                        ?: throw IllegalStateException("M4A direct file path unavailable")
                    M4aEncoder.createForFilePath(
                        outputPath = filePath,
                        sampleRateHz = sampleRate,
                        channels = outChannels,
                        bitrateKbps = config.bitrate.kbps
                    )
                }
            } else {
                mp3Encoder = Mp3Encoder(
                    sampleRateHz = sampleRate,
                    channels = outChannels,
                    bitrateKbps = config.bitrate.kbps,
                    quality = 4
                )
                outputStream = target.openOutputStream()
            }

            val framesPerChunk = (sampleRate / 50).coerceAtLeast(160) // ~20 ms chunks for crisp TalkBack gating
            val rawCaptureBuf = ShortArray(framesPerChunk * captureChannels.coerceAtLeast(1))
            val lookaheadBuffer = PcmLookaheadBuffer(
                maxBufferedChunks = if (initialAudioSettings.pauseOnTalkBackSpeech) {
                    TALKBACK_LOOKAHEAD_CHUNKS
                } else {
                    0
                }
            )
            activeLookaheadBuffer = lookaheadBuffer

            val interviewMixer = DualMicInterviewMixer()
            val primaryQueue = if (isDualConcurrentCapture) ArrayBlockingQueue<ShortArray>(16) else null
            val secondaryQueue = if (isDualConcurrentCapture) ArrayBlockingQueue<ShortArray>(16) else null

            if (isDualConcurrentCapture && primaryRecord != null && secondaryRecord != null &&
                primaryQueue != null && secondaryQueue != null
            ) {
                fun launchMicReader(record: AudioRecord, queue: ArrayBlockingQueue<ShortArray>): Job {
                    return serviceScope.launch(Dispatchers.IO) {
                        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }
                        val readBuf = ShortArray(framesPerChunk)
                        while (isCapturing) {
                            val count = record.read(readBuf, 0, framesPerChunk)
                            if (count > 0) {
                                val chunk = readBuf.copyOf(count)
                                if (!queue.offer(chunk)) {
                                    queue.poll()
                                    queue.offer(chunk)
                                }
                            } else if (count < 0) {
                                delay(5L)
                            }
                        }
                    }
                }
                primaryReaderJob = launchMicReader(primaryRecord, primaryQueue)
                secondaryReaderJob = launchMicReader(secondaryRecord, secondaryQueue)
            }

            fun commitChunkToEncoder(chunk: ShortArray) {
                if (chunk.isEmpty()) return
                var sumSquares = 0.0
                for (sample in chunk) {
                    val s = sample.toDouble()
                    sumSquares += s * s
                }
                val rms = sqrt(sumSquares / chunk.size)
                val normalizedRms = (rms / 32768.0).toFloat().coerceIn(0f, 1f)
                val db = if (normalizedRms > 0.0001f) {
                    (20f * log10(normalizedRms)).coerceIn(-60f, 0f)
                } else {
                    -60f
                }
                val visualAmp = ((db + 52f) / 52f).coerceIn(0.03f, 1f)

                val activeM4a = m4aEncoder
                if (activeM4a != null) {
                    activeM4a.encodePcm16(chunk, chunk.size)
                    totalBytesWritten = activeM4a.totalBytesEncoded
                } else {
                    val activeMp3 = mp3Encoder
                    val activeOut = outputStream
                    if (activeMp3 != null && activeOut != null) {
                        val encodedCount = activeMp3.encodePcm16(chunk, chunk.size, mp3Buffer)
                        if (encodedCount > 0) {
                            activeOut.write(mp3Buffer, 0, encodedCount)
                            totalBytesWritten += encodedCount
                        }
                    }
                }

                if (amplitudeWindow.size >= 64) {
                    amplitudeWindow.removeFirst()
                }
                amplitudeWindow.addLast(visualAmp)

                val now = SystemClock.elapsedRealtime()
                if (now - lastUiUpdateMs >= 45L) {
                    lastUiUpdateMs = now
                    val snapshot = amplitudeWindow.toList()
                    _state.update { prev ->
                        prev.copy(
                            encodedBytes = totalBytesWritten,
                            currentLevelDb = db,
                            amplitudes = snapshot
                        )
                    }
                }
            }

            while (isCapturing) {
                if (manualFlushRequested) {
                    manualFlushRequested = false
                    lookaheadBuffer.drainAll().forEach { commitChunkToEncoder(it) }
                }

                val captureGeneration = lookaheadBuffer.currentGeneration()
                val encodeSampleCount: Int = if (isDualConcurrentCapture && primaryQueue != null && secondaryQueue != null) {
                    val chunk1 = primaryQueue.poll(120L, TimeUnit.MILLISECONDS) ?: continue
                    val chunk2 = secondaryQueue.poll() ?: if (!interviewMixer.secondaryStreamSilent) {
                        secondaryQueue.poll(6L, TimeUnit.MILLISECONDS)
                    } else {
                        null
                    }

                    if (isPaused) continue
                    if (postResumeSkipChunks > 0) {
                        postResumeSkipChunks--
                        continue
                    }

                    interviewMixer.mixDualMic(
                        primaryPcm = chunk1,
                        primarySamples = chunk1.size,
                        secondaryPcm = chunk2 ?: ShortArray(0),
                        secondarySamples = chunk2?.size ?: 0,
                        outPcm = encodePcmBuf,
                        outChannels = outChannels
                    )
                } else {
                    val rec = primaryRecord ?: break
                    val readCount = rec.read(rawCaptureBuf, 0, rawCaptureBuf.size)
                    if (readCount <= 0) {
                        if (readCount < 0) delay(5L)
                        continue
                    }
                    if (isPaused) continue
                    if (postResumeSkipChunks > 0) {
                        postResumeSkipChunks--
                        continue
                    }

                    if (captureChannels == outChannels) {
                        System.arraycopy(rawCaptureBuf, 0, encodePcmBuf, 0, readCount)
                        readCount
                    } else if (captureChannels == 2 && outChannels == 1) {
                        val frames = readCount / 2
                        val mixWeight = if (useInterviewMode) 0.65f else 0.5f
                        for (i in 0 until frames) {
                            val mixed = (rawCaptureBuf[i * 2].toFloat() + rawCaptureBuf[i * 2 + 1].toFloat()) * mixWeight
                            encodePcmBuf[i] = AudioPreProcessor.softClampPcm16(mixed)
                        }
                        frames
                    } else {
                        // captureChannels == 1 && outChannels == 2
                        for (i in 0 until readCount) {
                            val sample = rawCaptureBuf[i]
                            encodePcmBuf[i * 2] = sample
                            encodePcmBuf[i * 2 + 1] = sample
                        }
                        readCount * 2
                    }
                }

                if (encodeSampleCount <= 0 || isPaused) continue

                val currentSettings = activeAudioSettings
                val targetLookahead = if (currentSettings.pauseOnTalkBackSpeech) {
                    TALKBACK_LOOKAHEAD_CHUNKS
                } else {
                    0
                }
                lookaheadBuffer.setMaxBufferedChunks(targetLookahead).forEach { excessChunk ->
                    if (!isPaused) commitChunkToEncoder(excessChunk)
                }

                preProcessor.processPcm16InPlace(
                    samples = encodePcmBuf,
                    sampleCount = encodeSampleCount,
                    channels = outChannels,
                    sampleRateHz = sampleRate,
                    isInterviewMode = useInterviewMode,
                    noiseReductionEnabled = currentSettings.noiseReductionEnabled,
                    noiseCancellingEnabled = currentSettings.noiseCancellingEnabled
                )

                val readyChunk = lookaheadBuffer.pushOrEmit(
                    pcmSamples = encodePcmBuf,
                    sampleCount = encodeSampleCount,
                    expectedGeneration = captureGeneration
                )
                if (readyChunk != null && !isPaused) {
                    commitChunkToEncoder(readyChunk)
                }
            }

            primaryReaderJob?.cancel()
            secondaryReaderJob?.cancel()
            runCatching { primaryRecord?.stop() }
            runCatching { secondaryRecord?.stop() }

            if (!discardOnFinish()) {
                val safeToDrainLookahead = !stoppedWhilePaused &&
                    !talkBackCoordinator.isAutoPausedByTalkBack &&
                    !(activeAudioSettings.pauseOnTalkBackSpeech && isTalkBackAudioCurrentlyPlaying())
                if (safeToDrainLookahead) {
                    lookaheadBuffer.drainAll().forEach { commitChunkToEncoder(it) }
                } else {
                    lookaheadBuffer.clearAndBumpGeneration()
                }
                val activeM4a = m4aEncoder
                if (activeM4a != null) {
                    activeM4a.flush()
                    totalBytesWritten = activeM4a.totalBytesEncoded
                    activeM4a.close()
                    m4aEncoder = null
                } else {
                    val activeMp3 = mp3Encoder
                    val activeOut = outputStream
                    if (activeMp3 != null && activeOut != null) {
                        val flushed = activeMp3.flush(mp3Buffer)
                        if (flushed > 0) {
                            activeOut.write(mp3Buffer, 0, flushed)
                            totalBytesWritten += flushed
                        }
                        activeOut.flush()
                    }
                }
            } else {
                lookaheadBuffer.clearAndBumpGeneration()
            }
        } catch (e: Exception) {
            primaryReaderJob?.cancel()
            secondaryReaderJob?.cancel()
            runCatching { m4aEncoder?.close() }
            m4aEncoder = null
            target.closeStream(outputStream)
            outputStream = null
            runCatching { mp3Encoder?.close() }
            mp3Encoder = null
            runCatching { preProcessor.release() }
            activePreProcessor = null
            activeLookaheadBuffer = null
            runCatching { primaryRecord?.release() }
            runCatching { secondaryRecord?.release() }
            finishWithError(e.message ?: "${target.audioFormat.label} encoding failed", target)
            return
        } finally {
            primaryReaderJob?.cancel()
            secondaryReaderJob?.cancel()
            runCatching { m4aEncoder?.close() }
            target.closeStream(outputStream)
            runCatching { mp3Encoder?.close() }
            runCatching { preProcessor.release() }
            activePreProcessor = null
            activeLookaheadBuffer = null
            runCatching { primaryRecord?.release() }
            runCatching { secondaryRecord?.release() }
        }

        val discarded = discardOnFinish()
        if (discarded || totalBytesWritten <= 0L) {
            target.discardAndDelete()
            _events.tryEmit(RecordingEvent.Discarded)
        } else {
            val saved = target.finalizeSuccess(accumulatedElapsedMs, totalBytesWritten)
            if (saved != null) {
                _events.tryEmit(RecordingEvent.Saved(saved))
            } else {
                target.discardAndDelete()
                _events.tryEmit(RecordingEvent.Error("Could not save ${target.audioFormat.label} recording"))
            }
        }

        resetToIdleAndStopForeground()
    }

    private fun finishWithError(message: String, target: DirectRecordingTarget) {
        target.discardAndDelete()
        _events.tryEmit(RecordingEvent.Error(message))
        resetToIdleAndStopForeground()
    }

    private fun resetToIdleAndStopForeground() {
        unregisterTalkBackPlaybackMonitor()
        talkBackResumeDebounceJob?.cancel()
        talkBackCoordinator.endSession()
        shouldDiscard = false
        isPaused = false
        currentTarget = null
        timerJob?.cancel()
        _state.value = LiveRecordingState()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startTimerLoop() {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            while (isActive) {
                val current = _state.value
                if (current.status == RecorderStatus.RECORDING && !isPaused) {
                    val totalMs = accumulatedElapsedMs + (SystemClock.elapsedRealtime() - lastSegmentStartClockMs)
                    _state.update { it.copy(elapsedMs = totalMs) }
                    if ((totalMs / 1000L) != (current.elapsedMs / 1000L)) {
                        updateNotification(
                            paused = false,
                            pausedByTalkBack = false,
                            elapsedMsOverride = totalMs
                        )
                    }
                }
                delay(100L)
            }
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(
        paused: Boolean,
        pausedByTalkBack: Boolean = false,
        elapsedMsOverride: Long? = null
    ) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val current = _state.value
        val notification = buildNotification(
            paused = paused,
            pausedByTalkBack = pausedByTalkBack,
            elapsedMs = elapsedMsOverride ?: current.elapsedMs,
            fileName = current.activeFileName ?: "Recording.${current.audioFormat.extension}"
        )
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(
        paused: Boolean,
        pausedByTalkBack: Boolean,
        elapsedMs: Long,
        fileName: String
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleActionIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, Mp3RecordingService::class.java).apply {
                action = if (paused) ACTION_RESUME else ACTION_PAUSE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopActionIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, Mp3RecordingService::class.java).apply {
                action = ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when {
            paused && pausedByTalkBack -> getString(R.string.status_paused_talkback)
            paused -> getString(R.string.notification_paused_title)
            else -> getString(R.string.notification_recording_title)
        }
        val formattedTime = FormatUtils.formatDuration(elapsedMs)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText("$formattedTime • $fileName")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(
                0,
                if (paused) "Resume" else "Pause",
                toggleActionIntent
            )
            .addAction(
                0,
                getString(R.string.label_save),
                stopActionIntent
            )
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterTalkBackPlaybackMonitor()
        talkBackResumeDebounceJob?.cancel()
        talkBackCoordinator.endSession()
        serviceScope.cancel()
    }

    companion object {
        private const val CHANNEL_ID = "mp3_recording_channel"
        private const val NOTIFICATION_ID = 1001
        private const val TALKBACK_RESUME_DEBOUNCE_MS = 260L
        private const val TALKBACK_SAFETY_POLL_MS = 25L
        private const val TALKBACK_LOOKAHEAD_CHUNKS = 15 // 15 * 20ms = 300 ms zero-leak rollback buffer
        private const val POST_RESUME_SKIP_CHUNKS = 3 // 3 * 20ms = 60 ms post-resume HAL tail guard

        const val ACTION_PAUSE = "com.android.abdullah.voicerecorder.mp3.ACTION_PAUSE"
        const val ACTION_RESUME = "com.android.abdullah.voicerecorder.mp3.ACTION_RESUME"
        const val ACTION_STOP = "com.android.abdullah.voicerecorder.mp3.ACTION_STOP"
        const val ACTION_DISCARD = "com.android.abdullah.voicerecorder.mp3.ACTION_DISCARD"
    }
}
