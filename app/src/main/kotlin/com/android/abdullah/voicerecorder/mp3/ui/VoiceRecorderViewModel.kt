package com.android.abdullah.voicerecorder.mp3.ui

import android.app.Application
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.android.abdullah.voicerecorder.mp3.audio.AudioHardwareHelper
import com.android.abdullah.voicerecorder.mp3.audio.Mp3AudioPlayer
import com.android.abdullah.voicerecorder.mp3.data.GitHubUpdateRepository
import com.android.abdullah.voicerecorder.mp3.data.InstallSessionEvent
import com.android.abdullah.voicerecorder.mp3.data.InstallSessionEventBus
import com.android.abdullah.voicerecorder.mp3.data.RecordingsRepository
import com.android.abdullah.voicerecorder.mp3.data.ReleaseCheckResult
import com.android.abdullah.voicerecorder.mp3.data.SdCardInfo
import com.android.abdullah.voicerecorder.mp3.data.SettingsRepository
import com.android.abdullah.voicerecorder.mp3.model.AppThemeMode
import com.android.abdullah.voicerecorder.mp3.model.GitHubReleaseInfo
import com.android.abdullah.voicerecorder.mp3.model.Mp3Bitrate
import com.android.abdullah.voicerecorder.mp3.model.Mp3ChannelMode
import com.android.abdullah.voicerecorder.mp3.model.Mp3Recording
import com.android.abdullah.voicerecorder.mp3.model.Mp3SampleRate
import com.android.abdullah.voicerecorder.mp3.model.PlaybackState
import com.android.abdullah.voicerecorder.mp3.model.RecorderStatus
import com.android.abdullah.voicerecorder.mp3.model.RecordingAudioSettings
import com.android.abdullah.voicerecorder.mp3.model.RecordingMicMode
import com.android.abdullah.voicerecorder.mp3.model.RecordingQualityConfig
import com.android.abdullah.voicerecorder.mp3.model.SortOrder
import com.android.abdullah.voicerecorder.mp3.model.StorageLocation
import com.android.abdullah.voicerecorder.mp3.model.UpdateUiState
import com.android.abdullah.voicerecorder.mp3.service.LiveRecordingState
import com.android.abdullah.voicerecorder.mp3.service.Mp3RecordingService
import com.android.abdullah.voicerecorder.mp3.service.RecordingEvent
import com.android.abdullah.voicerecorder.mp3.service.UpdateCheckEventBus
import com.android.abdullah.voicerecorder.mp3.service.UpdateCheckJobService
import com.android.abdullah.voicerecorder.mp3.util.DeviceUiHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

enum class MainDestination {
    RECORD,
    LIBRARY
}

class VoiceRecorderViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext
    private val recordingsRepository = RecordingsRepository(context)
    private val settingsRepository = SettingsRepository(context)
    private val updateRepository = GitHubUpdateRepository(context)
    private val audioPlayer = Mp3AudioPlayer(context)

    private val _recordingService = MutableStateFlow<Mp3RecordingService?>(null)
    private var serviceStateJob: Job? = null
    private var serviceEventsJob: Job? = null
    private var updateCheckJob: Job? = null
    private var periodicUpdateJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var updateInstallJob: Job? = null
    private var snoozeReminderJob: Job? = null
    private var resumeSessionCheckJob: Job? = null
    private var isBound = false
    private var activeInstallSessionId: Int? = null
    private var snoozeUntilMs = 0L
    private var lastUpdateCheckAtMs = 0L
    private var lastAutoOpenedTag: String? = null
    private val sdCardRefreshMutex = Mutex()
    private var hasLocalStorageOverride = false
    private var mediaBroadcastReceiver: BroadcastReceiver? = null
    private var storageVolumeCallback: Any? = null

    @Volatile
    private var sdCardDetectorOverride: (() -> SdCardInfo?)? = null

    private val _liveRecordingState = MutableStateFlow(LiveRecordingState())
    val liveRecordingState: StateFlow<LiveRecordingState> = _liveRecordingState.asStateFlow()

    val recorderStatus: StateFlow<RecorderStatus> = _liveRecordingState
        .map { it.status }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, RecorderStatus.IDLE)

    val qualityConfig: StateFlow<RecordingQualityConfig> = settingsRepository.qualityConfigFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, RecordingQualityConfig())

    private val _audioSettings = MutableStateFlow(RecordingAudioSettings())
    val audioSettings: StateFlow<RecordingAudioSettings> = _audioSettings.asStateFlow()
    private var hasUserChangedAudioSettings = false

    private val _builtInMicCount = MutableStateFlow(AudioHardwareHelper.getBuiltInMicrophoneCount(context))
    val builtInMicCount: StateFlow<Int> = _builtInMicCount.asStateFlow()

    val hasMultipleBuiltInMics: StateFlow<Boolean> = _builtInMicCount
        .map { it >= 2 }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, _builtInMicCount.value >= 2)

    val sortOrder: StateFlow<SortOrder> = settingsRepository.sortOrderFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, SortOrder.NEWEST)

    private val _storageLocation = MutableStateFlow(StorageLocation.INTERNAL)
    val storageLocation: StateFlow<StorageLocation> = _storageLocation.asStateFlow()

    private val _appTheme = MutableStateFlow(AppThemeMode.DARK)
    val appTheme: StateFlow<AppThemeMode> = _appTheme.asStateFlow()
    private var hasUserChangedTheme = false

    val sdCardTreeUri: StateFlow<String?> = settingsRepository.sdCardTreeUriFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _sdCardInfo = MutableStateFlow<SdCardInfo?>(null)
    val sdCardInfo: StateFlow<SdCardInfo?> = _sdCardInfo.asStateFlow()

    private val _showSdCardPrompt = MutableStateFlow(false)
    val showSdCardPrompt: StateFlow<Boolean> = _showSdCardPrompt.asStateFlow()

    private val _sdCardSafPickerEvents = MutableSharedFlow<Intent>(extraBufferCapacity = 4)
    val sdCardSafPickerEvents: SharedFlow<Intent> = _sdCardSafPickerEvents.asSharedFlow()

    private val _rawRecordings = MutableStateFlow<List<Mp3Recording>>(emptyList())
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val filteredRecordings: StateFlow<List<Mp3Recording>> = combine(
        _rawRecordings,
        _searchQuery,
        sortOrder
    ) { list, query, sort ->
        val trimmed = query.trim()
        val searched = if (trimmed.isEmpty()) {
            list
        } else {
            list.filter {
                it.displayName.contains(trimmed, ignoreCase = true) ||
                    it.fileName.contains(trimmed, ignoreCase = true)
            }
        }
        when (sort) {
            SortOrder.NEWEST -> searched.sortedByDescending { it.createdAtMillis }
            SortOrder.OLDEST -> searched.sortedBy { it.createdAtMillis }
            SortOrder.LONGEST -> searched.sortedByDescending { it.durationMs }
            SortOrder.LARGEST -> searched.sortedByDescending { it.sizeBytes }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playbackState: StateFlow<PlaybackState> = audioPlayer.playbackState

    private val _customDraftTitle = MutableStateFlow("")
    val customDraftTitle: StateFlow<String> = _customDraftTitle.asStateFlow()

    private val _isConvertingMp3 = MutableStateFlow(false)
    val isConvertingMp3: StateFlow<Boolean> = _isConvertingMp3.asStateFlow()

    private val _uiMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val uiMessages: SharedFlow<String> = _uiMessages.asSharedFlow()

    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    private val _showUpdateScreen = MutableStateFlow(false)
    val showUpdateScreen: StateFlow<Boolean> = _showUpdateScreen.asStateFlow()

    private val _showSettingsScreen = MutableStateFlow(false)
    val showSettingsScreen: StateFlow<Boolean> = _showSettingsScreen.asStateFlow()

    private val _installIntentEvents = MutableSharedFlow<Intent>(extraBufferCapacity = 4)
    val installIntentEvents: SharedFlow<Intent> = _installIntentEvents.asSharedFlow()

    private val _unknownSourceIntentEvents = MutableSharedFlow<Intent>(extraBufferCapacity = 4)
    val unknownSourceIntentEvents: SharedFlow<Intent> = _unknownSourceIntentEvents.asSharedFlow()

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? Mp3RecordingService.LocalBinder ?: return
            val svc = binder.getService()
            _recordingService.value = svc
            observeService(svc)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            _recordingService.value = null
            serviceStateJob?.cancel()
            serviceEventsJob?.cancel()
        }
    }

    init {
        viewModelScope.launch {
            settingsRepository.appThemeFlow.collect { saved ->
                if (!hasUserChangedTheme) {
                    _appTheme.value = saved
                }
            }
        }
        viewModelScope.launch {
            settingsRepository.audioSettingsFlow.collect { saved ->
                if (!hasUserChangedAudioSettings) {
                    _audioSettings.value = saved
                }
            }
        }
        viewModelScope.launch {
            settingsRepository.storageLocationFlow.collect { saved ->
                if (!hasLocalStorageOverride) {
                    _storageLocation.value = saved
                }
            }
        }
        viewModelScope.launch {
            audioSettings.collect { settings ->
                _recordingService.value?.updateAudioProcessingSettings(settings)
            }
        }
        registerSdCardMonitors()
        refreshBuiltInMicrophones()
        refreshSdCardStatus(promptIfNeeded = true)
        refreshRecordings()
        bindRecordingService()
        observeInstallSessionEvents()
        observeBackgroundUpdateBus()
        UpdateCheckJobService.schedulePeriodicChecks(context)
        checkForUpdates(autoOpenIfAvailable = true, silent = true)
        startPeriodicBackgroundChecks()
    }

    private fun observeBackgroundUpdateBus() {
        viewModelScope.launch {
            UpdateCheckEventBus.updates.collect { release ->
                updateCheckJob?.cancel()
                val installed = updateRepository.getInstalledVersion()
                applyUpdateAvailable(
                    installedVersion = installed.versionName,
                    release = release,
                    autoOpenIfAvailable = true
                )
            }
        }
    }

    private fun startPeriodicBackgroundChecks() {
        periodicUpdateJob?.cancel()
        periodicUpdateJob = viewModelScope.launch {
            while (isActive) {
                delay(BACKGROUND_CHECK_INTERVAL_MS)
                val state = _updateState.value
                if (state !is UpdateUiState.Checking &&
                    state !is UpdateUiState.Downloading &&
                    state !is UpdateUiState.Installing
                ) {
                    checkForUpdates(
                        autoOpenIfAvailable = _liveRecordingState.value.status == RecorderStatus.IDLE,
                        silent = true
                    )
                }
            }
        }
    }

    fun onAppForegrounded() {
        refreshBuiltInMicrophones()
        if (_liveRecordingState.value.status == RecorderStatus.IDLE) {
            refreshSdCardStatus(promptIfNeeded = true)
            refreshRecordings()
        }
        val elapsed = System.currentTimeMillis() - lastUpdateCheckAtMs
        val state = _updateState.value
        if (elapsed >= FOREGROUND_CHECK_COOLDOWN_MS &&
            state !is UpdateUiState.Checking &&
            state !is UpdateUiState.Downloading &&
            state !is UpdateUiState.Installing
        ) {
            checkForUpdates(
                autoOpenIfAvailable = _liveRecordingState.value.status == RecorderStatus.IDLE,
                silent = true
            )
        }
    }

    private fun registerSdCardMonitors() {
        if (mediaBroadcastReceiver == null) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val action = intent?.action ?: return
                    val isMount = action == Intent.ACTION_MEDIA_MOUNTED
                    refreshSdCardStatus(promptIfNeeded = isMount)
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_MEDIA_MOUNTED)
                addAction(Intent.ACTION_MEDIA_UNMOUNTED)
                addAction(Intent.ACTION_MEDIA_REMOVED)
                addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
                addAction(Intent.ACTION_MEDIA_EJECT)
                addDataScheme("file")
            }
            runCatching {
                ContextCompat.registerReceiver(
                    context,
                    receiver,
                    filter,
                    ContextCompat.RECEIVER_EXPORTED
                )
                mediaBroadcastReceiver = receiver
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && storageVolumeCallback == null) {
            val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            if (storageManager != null) {
                val callback = object : StorageManager.StorageVolumeCallback() {
                    override fun onStateChanged(volume: StorageVolume) {
                        if (volume.isRemovable && !volume.isPrimary) {
                            val mounted = volume.state == Environment.MEDIA_MOUNTED
                            refreshSdCardStatus(promptIfNeeded = mounted)
                        }
                    }
                }
                runCatching {
                    storageManager.registerStorageVolumeCallback(
                        ContextCompat.getMainExecutor(context),
                        callback
                    )
                    storageVolumeCallback = callback
                }
            }
        }
    }

    private fun unregisterSdCardMonitors() {
        mediaBroadcastReceiver?.let { receiver ->
            runCatching { context.unregisterReceiver(receiver) }
            mediaBroadcastReceiver = null
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            (storageVolumeCallback as? StorageManager.StorageVolumeCallback)?.let { callback ->
                val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
                runCatching { storageManager?.unregisterStorageVolumeCallback(callback) }
            }
            storageVolumeCallback = null
        }
    }

    private fun refreshSdCardStatus(promptIfNeeded: Boolean) {
        viewModelScope.launch {
            performRefreshSdCardStatus(promptIfNeeded = promptIfNeeded)
        }
    }

    internal fun refreshSdCardStatusForTest(promptIfNeeded: Boolean): Job {
        return viewModelScope.launch {
            performRefreshSdCardStatus(promptIfNeeded = promptIfNeeded)
        }
    }

    internal fun setSdCardDetectorForTest(detector: (() -> SdCardInfo?)?) {
        sdCardDetectorOverride = detector
    }

    internal fun clearForTest() {
        onCleared()
    }

    private suspend fun performRefreshSdCardStatus(promptIfNeeded: Boolean) {
        sdCardRefreshMutex.withLock {
            val detected = withContext(Dispatchers.IO) {
                (sdCardDetectorOverride ?: defaultSdCardDetectorForTest)?.invoke()
                    ?: recordingsRepository.detectMountedSdCard()
            }
            _sdCardInfo.value = detected

            val currentLocation = if (hasLocalStorageOverride) {
                _storageLocation.value
            } else {
                settingsRepository.storageLocationFlow.first().also { saved ->
                    if (!hasLocalStorageOverride) {
                        _storageLocation.value = saved
                    }
                }
            }

            if (detected == null) {
                _showSdCardPrompt.value = false
                settingsRepository.updateLastPromptedSdCardKey(null)
                if (currentLocation == StorageLocation.SD_CARD) {
                    hasLocalStorageOverride = true
                    _storageLocation.value = StorageLocation.INTERNAL
                    settingsRepository.updateStorageLocation(StorageLocation.INTERNAL)
                    refreshRecordings()
                    val msg = if (DeviceUiHelper.isTelevision(context)) {
                        "USB drive removed. Storage location switched to Internal Storage."
                    } else {
                        "SD card removed. Storage location switched to Internal Storage."
                    }
                    _uiMessages.tryEmit(msg)
                }
            } else {
                val cardKey = detected.stableKey
                if (currentLocation == StorageLocation.SD_CARD) {
                    if (settingsRepository.lastPromptedSdCardKeyFlow.first() != cardKey) {
                        settingsRepository.updateLastPromptedSdCardKey(cardKey)
                    }
                } else if (promptIfNeeded) {
                    val lastPromptedKey = settingsRepository.lastPromptedSdCardKeyFlow.first()
                    if (lastPromptedKey != cardKey) {
                        settingsRepository.updateLastPromptedSdCardKey(cardKey)
                        _showSdCardPrompt.value = true
                    }
                }
            }
        }
    }

    fun dismissSdCardPrompt() {
        _showSdCardPrompt.value = false
    }

    fun requestSwitchToSdCard() {
        if (_liveRecordingState.value.status != RecorderStatus.IDLE) {
            _uiMessages.tryEmit("Stop current recording before changing storage location")
            return
        }
        _showSdCardPrompt.value = false
        viewModelScope.launch {
            val sdCard = withContext(Dispatchers.IO) {
                (sdCardDetectorOverride ?: defaultSdCardDetectorForTest)?.invoke()
                    ?: recordingsRepository.detectMountedSdCard()
            }
            _sdCardInfo.value = sdCard
            if (sdCard == null) {
                hasLocalStorageOverride = true
                _storageLocation.value = StorageLocation.INTERNAL
                settingsRepository.updateStorageLocation(StorageLocation.INTERNAL)
                settingsRepository.updateLastPromptedSdCardKey(null)
                val notFoundLabel = if (DeviceUiHelper.isTelevision(context)) "USB drive" else "SD card"
                _uiMessages.tryEmit("$notFoundLabel not found")
                return@launch
            }
            val savedTree = settingsRepository.sdCardTreeUriFlow.first()
            val canWrite = withContext(Dispatchers.IO) {
                recordingsRepository.canWriteSdCardDirectly(sdCard, savedTree)
            }
            if (canWrite) {
                hasLocalStorageOverride = true
                _storageLocation.value = StorageLocation.SD_CARD
                settingsRepository.updateStorageLocation(StorageLocation.SD_CARD)
                settingsRepository.updateLastPromptedSdCardKey(sdCard.stableKey)
                refreshRecordings()
                val switchedLabel = DeviceUiHelper.removableStorageLowerLabel(context)
                _uiMessages.tryEmit("Storage location changed to $switchedLabel")
            } else {
                _sdCardSafPickerEvents.tryEmit(recordingsRepository.buildOpenSdCardTreeIntent())
            }
        }
    }

    fun onSdCardTreeSelected(uri: Uri?) {
        if (uri == null) return
        hasLocalStorageOverride = true
        _storageLocation.value = StorageLocation.SD_CARD
        viewModelScope.launch {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, flags)
            }
            settingsRepository.updateSdCardTreeUri(uri.toString())
            settingsRepository.updateStorageLocation(StorageLocation.SD_CARD)
            _sdCardInfo.value?.let { settingsRepository.updateLastPromptedSdCardKey(it.stableKey) }
            refreshRecordings()
            val switchedLabel = DeviceUiHelper.removableStorageLowerLabel(context)
            _uiMessages.tryEmit("Storage location changed to $switchedLabel")
        }
    }

    fun switchToInternalStorage() {
        if (_liveRecordingState.value.status != RecorderStatus.IDLE) {
            _uiMessages.tryEmit("Stop current recording before changing storage location")
            return
        }
        hasLocalStorageOverride = true
        _storageLocation.value = StorageLocation.INTERNAL
        viewModelScope.launch {
            settingsRepository.updateStorageLocation(StorageLocation.INTERNAL)
            refreshRecordings()
            _uiMessages.tryEmit("Storage location changed to Internal Storage")
        }
    }

    private fun observeInstallSessionEvents() {
        viewModelScope.launch {
            InstallSessionEventBus.events.collect { event ->
                when (event) {
                    is InstallSessionEvent.PendingUserAction -> {
                        // Keep UpdateUiState.Installing while the system PackageInstaller confirmation is active
                        _installIntentEvents.tryEmit(event.confirmIntent)
                    }

                    is InstallSessionEvent.Succeeded -> {
                        resumeSessionCheckJob?.cancel()
                        activeInstallSessionId = null
                        updateRepository.clearTrackedInstallSession()
                        _uiMessages.tryEmit("Update installed successfully")
                    }

                    is InstallSessionEvent.Aborted -> {
                        resumeSessionCheckJob?.cancel()
                        activeInstallSessionId = null
                        updateRepository.clearTrackedInstallSession()
                        val current = _updateState.value
                        if (current is UpdateUiState.Installing) {
                            _updateState.value = UpdateUiState.ReadyToInstall(
                                currentVersion = current.currentVersion,
                                release = current.release,
                                apkFilePath = current.apkFilePath,
                                needsUnknownSourcePermission = !updateRepository.canRequestPackageInstalls(),
                                signatureMismatch = !updateRepository.hasCompatibleSigningCertificate(File(current.apkFilePath))
                            )
                        }
                    }

                    is InstallSessionEvent.Failed -> {
                        resumeSessionCheckJob?.cancel()
                        activeInstallSessionId = null
                        updateRepository.clearTrackedInstallSession()
                        val current = _updateState.value
                        val installed = updateRepository.getInstalledVersion()
                        val release = when (current) {
                            is UpdateUiState.Installing -> current.release
                            is UpdateUiState.ReadyToInstall -> current.release
                            is UpdateUiState.Error -> current.release
                            else -> null
                        }
                        _updateState.value = UpdateUiState.Error(
                            currentVersion = installed.versionName,
                            message = event.message,
                            release = release
                        )
                        _uiMessages.tryEmit(event.message)
                    }

                    is InstallSessionEvent.SessionFinishedFailed -> {
                        if (activeInstallSessionId == event.sessionId) {
                            resumeSessionCheckJob?.cancel()
                            activeInstallSessionId = null
                            updateRepository.clearTrackedInstallSession()
                            val current = _updateState.value
                            if (current is UpdateUiState.Installing) {
                                _updateState.value = UpdateUiState.ReadyToInstall(
                                    currentVersion = current.currentVersion,
                                    release = current.release,
                                    apkFilePath = current.apkFilePath,
                                    needsUnknownSourcePermission = !updateRepository.canRequestPackageInstalls(),
                                    signatureMismatch = !updateRepository.hasCompatibleSigningCertificate(File(current.apkFilePath))
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun bindRecordingService() {
        if (!isBound) {
            val intent = Intent(context, Mp3RecordingService::class.java)
            isBound = context.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        }
    }

    private fun observeService(service: Mp3RecordingService) {
        serviceStateJob?.cancel()
        serviceEventsJob?.cancel()

        serviceStateJob = viewModelScope.launch {
            service.state.collect { state ->
                _liveRecordingState.value = state
            }
        }

        serviceEventsJob = viewModelScope.launch {
            service.events.collect { event ->
                when (event) {
                    is RecordingEvent.Saved -> {
                        _customDraftTitle.value = ""
                        refreshRecordings()
                        _uiMessages.tryEmit("Saved ${event.result.fileName}")
                    }
                    is RecordingEvent.Discarded -> {
                        _customDraftTitle.value = ""
                        _uiMessages.tryEmit("Recording discarded")
                    }
                    is RecordingEvent.Error -> {
                        _uiMessages.tryEmit(event.message)
                    }
                }
            }
        }
    }

    fun updateDraftTitle(title: String) {
        _customDraftTitle.value = title
    }

    fun startRecording() {
        audioPlayer.stopIfPlaying()

        val intent = Intent(context, Mp3RecordingService::class.java)
        context.startService(intent)

        val targetLocation = storageLocation.value
        val treeUri = sdCardTreeUri.value
        val customTitle = _customDraftTitle.value.takeIf { it.isNotBlank() }
        val config = qualityConfig.value
        val currentAudio = audioSettings.value.let { settings ->
            if (hasMultipleBuiltInMics.value) settings else settings.copy(micMode = RecordingMicMode.STANDARD)
        }

        val svc = _recordingService.value
        if (svc != null) {
            svc.startRecording(
                config = config,
                customTitle = customTitle,
                storageLocation = targetLocation,
                sdCardTreeUri = treeUri,
                audioSettings = currentAudio
            )
        } else {
            bindRecordingService()
            viewModelScope.launch {
                _recordingService.collect { boundSvc ->
                    if (boundSvc != null && boundSvc.state.value.status == RecorderStatus.IDLE) {
                        boundSvc.startRecording(
                            config = config,
                            customTitle = customTitle,
                            storageLocation = targetLocation,
                            sdCardTreeUri = treeUri,
                            audioSettings = currentAudio
                        )
                        return@collect
                    }
                }
            }
        }
    }

    fun pauseRecording() {
        _recordingService.value?.pauseRecording()
    }

    fun resumeRecording() {
        audioPlayer.stopIfPlaying()
        _recordingService.value?.resumeRecording()
    }

    fun stopAndSaveRecording() {
        _recordingService.value?.stopAndSaveRecording()
    }

    fun discardRecording() {
        _recordingService.value?.discardRecording()
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateSortOrder(order: SortOrder) {
        viewModelScope.launch {
            settingsRepository.updateSortOrder(order)
        }
    }

    fun updateBitrate(bitrate: Mp3Bitrate) {
        viewModelScope.launch {
            settingsRepository.updateBitrate(bitrate)
        }
    }

    fun updateSampleRate(sampleRate: Mp3SampleRate) {
        viewModelScope.launch {
            settingsRepository.updateSampleRate(sampleRate)
        }
    }

    fun updateChannelMode(channelMode: Mp3ChannelMode) {
        viewModelScope.launch {
            settingsRepository.updateChannelMode(channelMode)
        }
    }

    fun refreshBuiltInMicrophones() {
        _builtInMicCount.value = AudioHardwareHelper.getBuiltInMicrophoneCount(context)
    }

    internal fun setBuiltInMicCountForTest(count: Int) {
        _builtInMicCount.value = count
    }

    fun updateMicMode(micMode: RecordingMicMode) {
        if (_liveRecordingState.value.status != RecorderStatus.IDLE) {
            _uiMessages.tryEmit("Stop current recording before changing microphone mode")
            return
        }
        hasUserChangedAudioSettings = true
        _audioSettings.value = _audioSettings.value.copy(micMode = micMode)
        viewModelScope.launch {
            settingsRepository.updateMicMode(micMode)
        }
    }

    fun updateNoiseReductionEnabled(enabled: Boolean) {
        hasUserChangedAudioSettings = true
        _audioSettings.value = _audioSettings.value.copy(noiseReductionEnabled = enabled)
        viewModelScope.launch {
            settingsRepository.updateNoiseReductionEnabled(enabled)
        }
    }

    fun updateNoiseCancellingEnabled(enabled: Boolean) {
        hasUserChangedAudioSettings = true
        _audioSettings.value = _audioSettings.value.copy(noiseCancellingEnabled = enabled)
        viewModelScope.launch {
            settingsRepository.updateNoiseCancellingEnabled(enabled)
        }
    }

    fun updatePauseOnTalkBackSpeech(enabled: Boolean) {
        hasUserChangedAudioSettings = true
        _audioSettings.value = _audioSettings.value.copy(pauseOnTalkBackSpeech = enabled)
        viewModelScope.launch {
            settingsRepository.updatePauseOnTalkBackSpeech(enabled)
        }
    }

    fun updateAppTheme(themeMode: AppThemeMode) {
        hasUserChangedTheme = true
        _appTheme.value = themeMode
        viewModelScope.launch {
            settingsRepository.updateAppTheme(themeMode)
        }
    }

    fun openSettingsScreen() {
        refreshSdCardStatus(promptIfNeeded = false)
        _showSettingsScreen.value = true
    }

    fun dismissSettingsScreen() {
        _showSettingsScreen.value = false
    }

    fun refreshRecordings() {
        viewModelScope.launch {
            val treeUri = settingsRepository.sdCardTreeUriFlow.first()
            _rawRecordings.value = recordingsRepository.loadRecordings(treeUri)
        }
    }

    fun togglePlayback(recording: Mp3Recording) {
        audioPlayer.togglePlayPause(recording)
    }

    fun seekTo(positionMs: Long) {
        audioPlayer.seekTo(positionMs)
    }

    fun skipBy(deltaMs: Long) {
        audioPlayer.skipBy(deltaMs)
    }

    fun cyclePlaybackSpeed() {
        audioPlayer.cycleSpeed()
    }

    fun renameRecording(recording: Mp3Recording, newName: String) {
        viewModelScope.launch {
            val wasPlaying = playbackState.value.activeRecordingId == recording.id
            if (wasPlaying) {
                audioPlayer.stopIfPlaying(recording.id)
            }
            recordingsRepository.renameRecording(recording, newName)
                .onSuccess { updated ->
                    refreshRecordings()
                    _uiMessages.tryEmit("Renamed to ${updated.fileName}")
                }
                .onFailure { err ->
                    _uiMessages.tryEmit(err.message ?: "Rename failed")
                }
        }
    }

    fun deleteRecording(recording: Mp3Recording) {
        viewModelScope.launch {
            audioPlayer.stopIfPlaying(recording.id)
            val deleted = recordingsRepository.deleteRecording(recording)
            if (deleted) {
                refreshRecordings()
                _uiMessages.tryEmit("Deleted ${recording.fileName}")
            } else {
                _uiMessages.tryEmit("Could not delete file")
            }
        }
    }

    fun exportToDevice(recording: Mp3Recording) {
        viewModelScope.launch {
            recordingsRepository.exportToDeviceRecordings(recording)
                .onSuccess { msg -> _uiMessages.tryEmit(msg) }
                .onFailure { err -> _uiMessages.tryEmit(err.message ?: "Export failed") }
        }
    }

    fun buildShareIntent(recording: Mp3Recording): Intent? =
        recordingsRepository.buildShareIntent(recording)

    fun convertAudioUriToMp3(uri: Uri) {
        if (_isConvertingMp3.value) return
        viewModelScope.launch {
            _isConvertingMp3.value = true
            val cfg = qualityConfig.value
            val loc = settingsRepository.storageLocationFlow.first()
            val treeUri = settingsRepository.sdCardTreeUriFlow.first()
            recordingsRepository.convertUriToMp3(
                sourceUri = uri,
                bitrateKbps = cfg.bitrate.kbps,
                sampleRateHz = cfg.sampleRate.hz,
                channels = cfg.channelMode.channels,
                storageLocation = loc,
                sdCardTreeUri = treeUri
            ).onSuccess { saved ->
                refreshRecordings()
                _uiMessages.tryEmit("Converted to ${saved.fileName}")
            }.onFailure { err ->
                _uiMessages.tryEmit(err.message ?: "MP3 conversion failed")
            }
            _isConvertingMp3.value = false
        }
    }

    fun openUpdateScreen() {
        snoozeReminderJob?.cancel()
        snoozeUntilMs = 0L
        _showSettingsScreen.value = false
        _showUpdateScreen.value = true
        val state = _updateState.value
        if (state is UpdateUiState.Idle ||
            state is UpdateUiState.UpToDate ||
            (state is UpdateUiState.Error && state.release == null)
        ) {
            checkForUpdates(autoOpenIfAvailable = false)
        }
    }

    fun dismissUpdateScreen() {
        _showUpdateScreen.value = false
    }

    fun deferUpdateForLater() {
        _showUpdateScreen.value = false
        snoozeUntilMs = System.currentTimeMillis() + SNOOZE_UPDATE_LATER_MS
        snoozeReminderJob?.cancel()
        snoozeReminderJob = viewModelScope.launch {
            delay(SNOOZE_UPDATE_LATER_MS)
            snoozeUntilMs = 0L
            val state = _updateState.value
            if ((state is UpdateUiState.Available || state is UpdateUiState.ReadyToInstall) &&
                !_showUpdateScreen.value
            ) {
                if (_liveRecordingState.value.status != RecorderStatus.IDLE) {
                    _liveRecordingState.first { it.status == RecorderStatus.IDLE }
                }
                val latestState = _updateState.value
                if (latestState is UpdateUiState.Available || latestState is UpdateUiState.ReadyToInstall) {
                    _showUpdateScreen.value = true
                }
            }
        }
    }

    fun checkForUpdates(
        autoOpenIfAvailable: Boolean = false,
        silent: Boolean = false
    ) {
        updateCheckJob?.cancel()
        updateCheckJob = viewModelScope.launch {
            lastUpdateCheckAtMs = System.currentTimeMillis()
            val installed = updateRepository.getInstalledVersion()

            if (!silent) {
                _updateState.value = UpdateUiState.Checking(installed.versionName)
            }
            runCatching {
                updateRepository.checkLatestRelease(GitHubUpdateRepository.TRUSTED_GITHUB_REPO)
            }.onSuccess { result ->
                when (result) {
                    is ReleaseCheckResult.UpdateAvailable -> {
                        applyUpdateAvailable(
                            installedVersion = installed.versionName,
                            release = result.release,
                            autoOpenIfAvailable = autoOpenIfAvailable
                        )
                    }
                    is ReleaseCheckResult.UpToDate -> {
                        _updateState.value = UpdateUiState.UpToDate(
                            currentVersion = installed.versionName,
                            latestVersion = result.latestVersion
                        )
                    }
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                val current = _updateState.value
                val hasActiveRelease = current is UpdateUiState.Available ||
                    current is UpdateUiState.ReadyToInstall ||
                    current is UpdateUiState.Downloading ||
                    current is UpdateUiState.Installing
                if (!silent && !hasActiveRelease) {
                    _updateState.value = UpdateUiState.Error(
                        currentVersion = installed.versionName,
                        message = err.message ?: "Unable to check for updates. Please try again."
                    )
                }
            }
        }
    }

    private fun applyUpdateAvailable(
        installedVersion: String,
        release: GitHubReleaseInfo,
        autoOpenIfAvailable: Boolean
    ) {
        val current = _updateState.value
        if (current is UpdateUiState.Downloading || current is UpdateUiState.Installing) {
            return
        }
        val cachedApk = updateRepository.findValidDownloadedApk(release)
        if (cachedApk != null) {
            _updateState.value = UpdateUiState.ReadyToInstall(
                currentVersion = installedVersion,
                release = release,
                apkFilePath = cachedApk.absolutePath,
                needsUnknownSourcePermission = !updateRepository.canRequestPackageInstalls(),
                signatureMismatch = !updateRepository.hasCompatibleSigningCertificate(cachedApk)
            )
        } else {
            _updateState.value = UpdateUiState.Available(
                currentVersion = installedVersion,
                release = release
            )
        }
        val isSnoozed = System.currentTimeMillis() < snoozeUntilMs
        if (autoOpenIfAvailable &&
            !isSnoozed &&
            _liveRecordingState.value.status == RecorderStatus.IDLE &&
            lastAutoOpenedTag != release.tagName
        ) {
            lastAutoOpenedTag = release.tagName
            _showUpdateScreen.value = true
        }
    }

    fun downloadUpdate() {
        val currentState = _updateState.value
        val release = when (currentState) {
            is UpdateUiState.Available -> currentState.release
            is UpdateUiState.Error -> currentState.release
            else -> null
        } ?: return

        snoozeReminderJob?.cancel()
        snoozeUntilMs = 0L
        val installed = updateRepository.getInstalledVersion()
        updateDownloadJob?.cancel()
        updateDownloadJob = viewModelScope.launch {
            _updateState.value = UpdateUiState.Downloading(
                currentVersion = installed.versionName,
                release = release,
                downloadedBytes = 0L,
                totalBytes = release.apkSizeBytes,
                progress = if (release.apkSizeBytes > 0L) 0f else null
            )

            runCatching {
                updateRepository.downloadApk(
                    release = release
                ) { downloaded, total ->
                    val progress = if (total > 0L) {
                        (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    } else {
                        null
                    }
                    _updateState.value = UpdateUiState.Downloading(
                        currentVersion = installed.versionName,
                        release = release,
                        downloadedBytes = downloaded,
                        totalBytes = total,
                        progress = progress
                    )
                }
            }.onSuccess { apkFile ->
                val canInstall = updateRepository.canRequestPackageInstalls()
                val signatureMismatch = !updateRepository.hasCompatibleSigningCertificate(apkFile)
                _updateState.value = UpdateUiState.ReadyToInstall(
                    currentVersion = installed.versionName,
                    release = release,
                    apkFilePath = apkFile.absolutePath,
                    needsUnknownSourcePermission = !canInstall,
                    signatureMismatch = signatureMismatch
                )
            }.onFailure { err ->
                if (err is CancellationException) {
                    _updateState.value = UpdateUiState.Available(
                        currentVersion = installed.versionName,
                        release = release
                    )
                } else {
                    _updateState.value = UpdateUiState.Error(
                        currentVersion = installed.versionName,
                        message = err.message ?: "Failed to download update APK.",
                        release = release
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        updateDownloadJob?.cancel()
    }

    fun onInstallNowClicked() {
        snoozeReminderJob?.cancel()
        snoozeUntilMs = 0L
        val state = _updateState.value as? UpdateUiState.ReadyToInstall ?: return
        val apkFile = File(state.apkFilePath)
        if (!updateRepository.isValidUpdateApk(apkFile)) {
            _updateState.value = UpdateUiState.Available(
                currentVersion = state.currentVersion,
                release = state.release
            )
            _uiMessages.tryEmit("Downloaded APK is missing or invalid. Please download again.")
            return
        }

        if (!updateRepository.canRequestPackageInstalls()) {
            _updateState.value = state.copy(needsUnknownSourcePermission = true)
            return
        }

        startInAppInstall(state.currentVersion, state.release, apkFile)
    }

    fun onRequestUnknownSourcePermission() {
        _unknownSourceIntentEvents.tryEmit(updateRepository.buildUnknownSourcesSettingsIntent())
    }

    fun refreshInstallPermissionState() {
        when (val state = _updateState.value) {
            is UpdateUiState.ReadyToInstall -> {
                val canInstall = updateRepository.canRequestPackageInstalls()
                if (state.needsUnknownSourcePermission != !canInstall) {
                    _updateState.value = state.copy(needsUnknownSourcePermission = !canInstall)
                }
            }

            is UpdateUiState.Installing -> {
                resumeSessionCheckJob?.cancel()
                resumeSessionCheckJob = viewModelScope.launch {
                    // Allow brief window for any pending PackageInstaller broadcast (Aborted/Failed)
                    delay(350L)
                    val current = _updateState.value as? UpdateUiState.Installing ?: return@launch
                    val stillInstalling = updateRepository.isInstallSessionInProgress(activeInstallSessionId)
                    if (!stillInstalling) {
                        activeInstallSessionId = null
                        updateRepository.clearTrackedInstallSession()
                        _updateState.value = UpdateUiState.ReadyToInstall(
                            currentVersion = current.currentVersion,
                            release = current.release,
                            apkFilePath = current.apkFilePath,
                            needsUnknownSourcePermission = !updateRepository.canRequestPackageInstalls(),
                            signatureMismatch = !updateRepository.hasCompatibleSigningCertificate(File(current.apkFilePath))
                        )
                    }
                }
            }

            else -> Unit
        }
    }

    private fun startInAppInstall(
        currentVersion: String,
        release: GitHubReleaseInfo,
        apkFile: File
    ) {
        if (!GitHubUpdateRepository.isTrustedReleaseDownloadUrl(release.apkDownloadUrl) ||
            !updateRepository.isValidUpdateApk(apkFile)
        ) {
            _updateState.value = UpdateUiState.Error(
                currentVersion = currentVersion,
                message = "Update APK failed integrity or signature verification.",
                release = release
            )
            return
        }
        updateInstallJob?.cancel()
        resumeSessionCheckJob?.cancel()
        updateInstallJob = viewModelScope.launch {
            _updateState.value = UpdateUiState.Installing(
                currentVersion = currentVersion,
                release = release,
                apkFilePath = apkFile.absolutePath
            )
            runCatching {
                updateRepository.installApkViaPackageInstaller(apkFile)
            }.onSuccess { sessionId ->
                activeInstallSessionId = sessionId
            }.onFailure { err ->
                if (err is CancellationException) throw err
                activeInstallSessionId = null
                updateRepository.clearTrackedInstallSession()
                // Fallback to ACTION_VIEW package installer if session creation fails on an OEM ROM
                _updateState.value = UpdateUiState.ReadyToInstall(
                    currentVersion = currentVersion,
                    release = release,
                    apkFilePath = apkFile.absolutePath,
                    needsUnknownSourcePermission = !updateRepository.canRequestPackageInstalls(),
                    signatureMismatch = !updateRepository.hasCompatibleSigningCertificate(apkFile)
                )
                _installIntentEvents.tryEmit(updateRepository.buildInstallApkIntent(apkFile))
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        unregisterSdCardMonitors()
        updateCheckJob?.cancel()
        periodicUpdateJob?.cancel()
        updateDownloadJob?.cancel()
        updateInstallJob?.cancel()
        snoozeReminderJob?.cancel()
        resumeSessionCheckJob?.cancel()
        updateRepository.unregisterInstallSessionCallback()
        audioPlayer.release()
        if (isBound) {
            try {
                context.unbindService(serviceConnection)
            } catch (_: Exception) {
            }
            isBound = false
        }
    }

    companion object {
        private const val BACKGROUND_CHECK_INTERVAL_MS = 60L * 1000L
        private const val FOREGROUND_CHECK_COOLDOWN_MS = 30L * 1000L
        private const val SNOOZE_UPDATE_LATER_MS = 5L * 60L * 1000L

        @Volatile
        internal var defaultSdCardDetectorForTest: (() -> SdCardInfo?)? = null
    }
}
