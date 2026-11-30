package com.android.abdullah.voicerecorder.mp3.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.android.abdullah.voicerecorder.mp3.model.AppThemeMode
import com.android.abdullah.voicerecorder.mp3.model.Mp3Bitrate
import com.android.abdullah.voicerecorder.mp3.model.Mp3ChannelMode
import com.android.abdullah.voicerecorder.mp3.model.Mp3SampleRate
import com.android.abdullah.voicerecorder.mp3.model.RecordingAudioSettings
import com.android.abdullah.voicerecorder.mp3.model.RecordingMicMode
import com.android.abdullah.voicerecorder.mp3.model.RecordingQualityConfig
import com.android.abdullah.voicerecorder.mp3.model.SortOrder
import com.android.abdullah.voicerecorder.mp3.model.StorageLocation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.recorderDataStore: DataStore<Preferences> by preferencesDataStore(name = "mp3_recorder_prefs")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val BITRATE_KBPS = intPreferencesKey("bitrate_kbps")
        val SAMPLE_RATE_HZ = intPreferencesKey("sample_rate_hz")
        val CHANNELS = intPreferencesKey("channels")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val STORAGE_LOCATION = stringPreferencesKey("storage_location")
        val SD_CARD_TREE_URI = stringPreferencesKey("sd_card_tree_uri")
        val APP_THEME = stringPreferencesKey("app_theme")
        val MIC_MODE = stringPreferencesKey("mic_mode")
        val NOISE_REDUCTION_ENABLED = booleanPreferencesKey("noise_reduction_enabled")
        val NOISE_CANCELLING_ENABLED = booleanPreferencesKey("noise_cancelling_enabled")
        val PAUSE_ON_TALKBACK_SPEECH = booleanPreferencesKey("pause_on_talkback_speech")
        val LAST_PROMPTED_SD_CARD_KEY = stringPreferencesKey("last_prompted_sd_card_key")
    }

    val qualityConfigFlow: Flow<RecordingQualityConfig> = context.recorderDataStore.data.map { prefs ->
        RecordingQualityConfig(
            bitrate = Mp3Bitrate.fromKbps(prefs[Keys.BITRATE_KBPS] ?: Mp3Bitrate.KBPS_192.kbps),
            sampleRate = Mp3SampleRate.fromHz(prefs[Keys.SAMPLE_RATE_HZ] ?: Mp3SampleRate.HZ_44100.hz),
            channelMode = Mp3ChannelMode.fromChannels(prefs[Keys.CHANNELS] ?: Mp3ChannelMode.MONO.channels)
        )
    }

    val audioSettingsFlow: Flow<RecordingAudioSettings> = context.recorderDataStore.data.map { prefs ->
        RecordingAudioSettings(
            micMode = RecordingMicMode.fromName(prefs[Keys.MIC_MODE]),
            noiseReductionEnabled = prefs[Keys.NOISE_REDUCTION_ENABLED] ?: true,
            noiseCancellingEnabled = prefs[Keys.NOISE_CANCELLING_ENABLED] ?: true,
            pauseOnTalkBackSpeech = prefs[Keys.PAUSE_ON_TALKBACK_SPEECH] ?: true
        )
    }

    val sortOrderFlow: Flow<SortOrder> = context.recorderDataStore.data.map { prefs ->
        val saved = prefs[Keys.SORT_ORDER]
        SortOrder.entries.find { it.name == saved } ?: SortOrder.NEWEST
    }

    val storageLocationFlow: Flow<StorageLocation> = context.recorderDataStore.data.map { prefs ->
        val saved = prefs[Keys.STORAGE_LOCATION]
        StorageLocation.entries.find { it.name == saved } ?: StorageLocation.INTERNAL
    }

    val sdCardTreeUriFlow: Flow<String?> = context.recorderDataStore.data.map { prefs ->
        prefs[Keys.SD_CARD_TREE_URI]
    }

    val lastPromptedSdCardKeyFlow: Flow<String?> = context.recorderDataStore.data.map { prefs ->
        prefs[Keys.LAST_PROMPTED_SD_CARD_KEY]
    }

    val appThemeFlow: Flow<AppThemeMode> = context.recorderDataStore.data.map { prefs ->
        val saved = prefs[Keys.APP_THEME]
        AppThemeMode.entries.find { it.name == saved } ?: AppThemeMode.DARK
    }

    suspend fun updateBitrate(bitrate: Mp3Bitrate) {
        context.recorderDataStore.edit { prefs ->
            prefs[Keys.BITRATE_KBPS] = bitrate.kbps
        }
    }

    suspend fun updateSampleRate(sampleRate: Mp3SampleRate) {
        context.recorderDataStore.edit { prefs ->
            prefs[Keys.SAMPLE_RATE_HZ] = sampleRate.hz
        }
    }

    suspend fun updateChannelMode(channelMode: Mp3ChannelMode) {
        context.recorderDataStore.edit { prefs ->
            prefs[Keys.CHANNELS] = channelMode.channels
        }
    }

    suspend fun updateMicMode(micMode: RecordingMicMode) {
        context.recorderDataStore.edit { prefs ->
            prefs[Keys.MIC_MODE] = micMode.name
        }
    }

    suspend fun updateNoiseReductionEnabled(enabled: Boolean) {
        context.recorderDataStore.edit { prefs ->
            prefs[Keys.NOISE_REDUCTION_ENABLED] = enabled
        }
    }

    suspend fun updateNoiseCancellingEnabled(enabled: Boolean) {
        context.recorderDataStore.edit { prefs ->
            prefs[Keys.NOISE_CANCELLING_ENABLED] = enabled
        }
    }

    suspend fun updatePauseOnTalkBackSpeech(enabled: Boolean) {
        context.recorderDataStore.edit { prefs ->
            prefs[Keys.PAUSE_ON_TALKBACK_SPEECH] = enabled
        }
    }

    suspend fun updateSortOrder(sortOrder: SortOrder) {
        context.recorderDataStore.edit { prefs ->
            prefs[Keys.SORT_ORDER] = sortOrder.name
        }
    }

    suspend fun updateStorageLocation(location: StorageLocation) {
        context.recorderDataStore.edit { prefs ->
            prefs[Keys.STORAGE_LOCATION] = location.name
        }
    }

    suspend fun updateSdCardTreeUri(treeUri: String?) {
        context.recorderDataStore.edit { prefs ->
            if (treeUri.isNullOrBlank()) {
                prefs.remove(Keys.SD_CARD_TREE_URI)
            } else {
                prefs[Keys.SD_CARD_TREE_URI] = treeUri
            }
        }
    }

    suspend fun updateLastPromptedSdCardKey(key: String?) {
        context.recorderDataStore.edit { prefs ->
            if (key.isNullOrBlank()) {
                prefs.remove(Keys.LAST_PROMPTED_SD_CARD_KEY)
            } else {
                prefs[Keys.LAST_PROMPTED_SD_CARD_KEY] = key
            }
        }
    }

    suspend fun updateAppTheme(themeMode: AppThemeMode) {
        context.recorderDataStore.edit { prefs ->
            prefs[Keys.APP_THEME] = themeMode.name
        }
    }
}
