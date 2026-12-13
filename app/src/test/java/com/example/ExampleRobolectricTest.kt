package com.android.abdullah.voicerecorder.mp3

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioAttributes
import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.android.abdullah.voicerecorder.mp3.audio.AudioPreProcessor
import com.android.abdullah.voicerecorder.mp3.data.GitHubUpdateRepository
import com.android.abdullah.voicerecorder.mp3.data.InstalledVersionInfo
import com.android.abdullah.voicerecorder.mp3.data.RecordingsRepository
import com.android.abdullah.voicerecorder.mp3.data.SdCardInfo
import com.android.abdullah.voicerecorder.mp3.data.SettingsRepository
import com.android.abdullah.voicerecorder.mp3.model.AppThemeMode
import com.android.abdullah.voicerecorder.mp3.model.GitHubReleaseInfo
import com.android.abdullah.voicerecorder.mp3.model.Mp3Bitrate
import com.android.abdullah.voicerecorder.mp3.model.Mp3SampleRate
import com.android.abdullah.voicerecorder.mp3.model.RecorderStatus
import com.android.abdullah.voicerecorder.mp3.model.RecordingAudioFormat
import com.android.abdullah.voicerecorder.mp3.model.RecordingAudioSettings
import com.android.abdullah.voicerecorder.mp3.model.RecordingMicMode
import com.android.abdullah.voicerecorder.mp3.model.RecordingQualityConfig
import com.android.abdullah.voicerecorder.mp3.model.StorageLocation
import com.android.abdullah.voicerecorder.mp3.model.UpdateUiState
import com.android.abdullah.voicerecorder.mp3.service.LiveRecordingState
import com.android.abdullah.voicerecorder.mp3.service.PcmLookaheadBuffer
import com.android.abdullah.voicerecorder.mp3.service.TalkBackPauseCoordinator
import com.android.abdullah.voicerecorder.mp3.service.isTalkBackAudioPlayback
import com.android.abdullah.voicerecorder.mp3.ui.VoiceRecorderApp
import com.android.abdullah.voicerecorder.mp3.ui.VoiceRecorderViewModel
import com.android.abdullah.voicerecorder.mp3.ui.components.QualitySettingsSheet
import com.android.abdullah.voicerecorder.mp3.ui.screens.RecordScreen
import com.android.abdullah.voicerecorder.mp3.ui.screens.SettingsScreen
import com.android.abdullah.voicerecorder.mp3.ui.screens.UpdateScreen
import com.android.abdullah.voicerecorder.mp3.ui.theme.VoiceRecorderTheme
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Voice Recorder", appName)
    }

    @Test
    fun `app version is 2_0_3 with versionCode 17`() {
        assertEquals(17, BuildConfig.VERSION_CODE)
        assertEquals("2.0.3", BuildConfig.VERSION_NAME)
    }

    @Test
    fun `manifest declares required audio and update install permissions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(perms.contains(Manifest.permission.INTERNET))
        assertTrue(perms.contains(Manifest.permission.RECORD_AUDIO))
        assertTrue(perms.contains(Manifest.permission.FOREGROUND_SERVICE))
        assertTrue(perms.contains(Manifest.permission.FOREGROUND_SERVICE_MICROPHONE))
        assertTrue(perms.contains(Manifest.permission.POST_NOTIFICATIONS))
        assertTrue(perms.contains(Manifest.permission.REQUEST_INSTALL_PACKAGES))
    }

    @Test
    fun `default mp3 filename matches Recording timestamp format in Music Voice Recorder`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = RecordingsRepository(context)
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 23, 14, 5, 9)
        }
        val file = repo.createNewMp3File(customTitle = null, timestampDate = cal.time)
        assertEquals("Recording_23_11_2026_14_05_09.mp3", file.name)
        assertTrue(file.absolutePath.contains("Music/Voice Recorder"))
    }

    @Test
    fun `sd card prompt and storage switch strings match specification`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Save recordings to SD cards?", context.getString(R.string.sd_card_prompt_title))
        assertEquals("Cancel", context.getString(R.string.action_cancel))
        assertEquals("Change", context.getString(R.string.action_change))
        assertEquals(
            "Change storage location to Internal Storage",
            context.getString(R.string.action_switch_to_internal)
        )
        assertEquals(
            "Change storage location to SD card",
            context.getString(R.string.action_switch_to_sd_card)
        )
    }

    @Test
    fun `record screen is minimal and renders material transport buttons when recording`() {
        val state = androidx.compose.runtime.mutableStateOf(
            LiveRecordingState(status = RecorderStatus.IDLE)
        )
        composeRule.setContent {
            VoiceRecorderTheme {
                RecordScreen(
                    liveState = state.value,
                    draftTitle = "",
                    onDraftTitleChange = {},
                    onStartRecording = {},
                    onPauseRecording = {},
                    onResumeRecording = {},
                    onStopAndSave = {},
                    onDiscard = {}
                )
            }
        }
        composeRule.onNodeWithTag("primary_record_button").assertIsDisplayed()
        composeRule.onNodeWithText("Record").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Start MP3 recording").assertDoesNotExist()

        state.value = LiveRecordingState(
            status = RecorderStatus.RECORDING,
            activeFileName = "Recording_test.mp3",
            encodedBytes = 2048L
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("primary_record_button").assertIsDisplayed()
        composeRule.onNodeWithTag("stop_save_button").assertIsDisplayed()
        composeRule.onNodeWithTag("discard_recording_button").assertIsDisplayed()
        composeRule.onNodeWithText("Pause").assertIsDisplayed()
        composeRule.onNodeWithText("Save").assertIsDisplayed()
        composeRule.onNodeWithText("Discard").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Pause recording").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Save MP3").assertDoesNotExist()
        composeRule.onNodeWithTag("quality_pill_button").assertDoesNotExist()
        composeRule.onNodeWithText("libffmpeg.so", substring = true).assertDoesNotExist()

        state.value = state.value.copy(status = RecorderStatus.PAUSED)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Resume").assertIsDisplayed()
        composeRule.onNodeWithText("Save").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Resume recording").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Save MP3").assertDoesNotExist()
    }

    @Test
    fun `more options menu shows settings and updates and settings opens quality sheet`() {
        composeRule.setContent {
            VoiceRecorderTheme {
                VoiceRecorderApp()
            }
        }

        composeRule.onNodeWithTag("more_options_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("menu_quality_settings").assertDoesNotExist()
        composeRule.onNodeWithTag("menu_check_updates").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_settings").assertIsDisplayed().performClick()

        composeRule.onNodeWithTag("settings_theme_option").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_quality_option").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_github_option").performScrollTo().assertIsDisplayed()

        // Quality Settings opens the existing bitrate/sample-rate/channel bottom sheet
        composeRule.onNodeWithTag("settings_quality_option").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bitrate_192").assertIsDisplayed()
    }

    @Test
    fun `settings theme option switches between light and dark theme`() {
        composeRule.setContent {
            VoiceRecorderTheme {
                VoiceRecorderApp()
            }
        }

        composeRule.onNodeWithTag("more_options_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("menu_settings").assertIsDisplayed().performClick()

        composeRule.onNodeWithTag("settings_theme_option").performClick()
        composeRule.onNodeWithTag("theme_picker_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_option_light").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Light Theme").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_theme_option").performClick()
        composeRule.onNodeWithTag("theme_option_dark").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Dark Theme").assertIsDisplayed()
    }

    @Test
    fun `github release json parser extracts version notes and apk asset`() {
        val releaseJson = JSONObject().apply {
            put("tag_name", "v1.0.3-build.18")
            put("name", "Voice Recorder v1.0.3 (Build #18)")
            put("body", "## Voice Recorder v1.0.3\n- Added faster export\nversionCode=4")
            put("published_at", "2026-11-25T10:00:00Z")
            put("draft", false)
            put(
                "assets",
                JSONArray().put(
                    JSONObject().apply {
                        put("name", "voice-recorder-v1.0.3-release.apk")
                        put("browser_download_url", "https://github.com/example/repo/releases/download/v1.0.3/voice-recorder-v1.0.3-release.apk")
                        put("size", 24_000_000L)
                    }
                )
            )
        }

        val parsed = GitHubUpdateRepository.parseReleaseJson(releaseJson)
        assertNotNull(parsed)
        assertEquals("1.0.3", parsed!!.versionName)
        assertEquals(4L, parsed.versionCode)
        assertTrue(parsed.releaseNotes.contains("Added faster export"))
        assertTrue(
            GitHubUpdateRepository.isRemoteNewer(
                parsed,
                InstalledVersionInfo(versionName = "1.0.2", versionCode = 3L)
            )
        )
        assertFalse(
            GitHubUpdateRepository.isRemoteNewer(
                parsed,
                InstalledVersionInfo(versionName = "1.0.3", versionCode = 4L)
            )
        )
    }

    @Test
    fun `update screen morphs primary button renders markdown and hides github release names`() {
        val sampleRelease = GitHubReleaseInfo(
            tagName = "v1.0.7-build.45",
            releaseName = "GitHub Release Secret Title v1.0.7",
            versionName = "1.0.7",
            versionCode = 10L,
            releaseNotes = "## What is new\n- Improved **update flow** with `MarkdownViewer`\n- Fixed *TalkBack* reading",
            publishedAt = "2026-11-28T10:00:00Z",
            apkAssetName = "voice-recorder-v1.0.7-release.apk",
            apkDownloadUrl = "https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/download/v1.0.7/voice-recorder-v1.0.7-release.apk",
            apkSizeBytes = 10_485_760L
        )
        val uiState = androidx.compose.runtime.mutableStateOf<UpdateUiState>(
            UpdateUiState.Available("1.0.6.2", sampleRelease)
        )
        var updateLaterClicks = 0

        composeRule.setContent {
            VoiceRecorderTheme {
                UpdateScreen(
                    updateState = uiState.value,
                    onBack = {},
                    onUpdateLater = { updateLaterClicks++ },
                    onCheckAgain = {},
                    onDownloadUpdate = {},
                    onCancelDownload = {},
                    onInstallNow = {},
                    onRequestUnknownSourcePermission = {},
                    onRefreshInstallPermission = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("update_repo_input").assertDoesNotExist()
        composeRule.onNodeWithTag("update_change_repo_button").assertDoesNotExist()
        composeRule.onNodeWithText(GitHubUpdateRepository.TRUSTED_GITHUB_REPO, substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("GitHub Release Secret Title", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("voice-recorder-v1.0.7-release.apk", substring = true).assertDoesNotExist()

        composeRule.onNodeWithText("Update available").assertIsDisplayed()
        composeRule.onNodeWithText("UPDATE AVAILABLE").assertDoesNotExist()
        composeRule.onNodeWithText("Version 1.0.7").assertIsDisplayed()
        composeRule.onNodeWithText("Current: Version 1.0.6.2").assertIsDisplayed()

        // Release notes rendered as separate accessible blocks with punctuation without raw ##, ---, **, *, or backticks
        composeRule.onNodeWithTag("update_release_notes_body").assertIsDisplayed()
        composeRule.onNodeWithText("What is new.")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeRule.onNodeWithText("- Improved update flow with MarkdownViewer.").assertIsDisplayed()
        composeRule.onNodeWithText("- Fixed TalkBack reading.").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("##", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("---", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("**update flow**", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("`MarkdownViewer`", substring = true).assertDoesNotExist()

        composeRule.onNodeWithTag("update_primary_action_button").assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithText("Download Update").assertIsDisplayed()
        composeRule.onNodeWithTag("update_later_button").assertIsDisplayed().performClick()
        assertEquals(1, updateLaterClicks)

        uiState.value = UpdateUiState.Downloading("1.0.6.2", sampleRelease, 5_242_880L, 10_485_760L, 0.5f)
        composeRule.onNodeWithTag("update_progress_bar").assertIsDisplayed()
        composeRule.onNodeWithText("Downloading… (50%)").assertIsDisplayed()

        uiState.value = UpdateUiState.ReadyToInstall("1.0.6.2", sampleRelease, "/tmp/app.apk", needsUnknownSourcePermission = false)
        composeRule.onNodeWithTag("update_primary_action_button").assertIsEnabled()
        composeRule.onNodeWithText("Install Now").assertIsDisplayed()

        uiState.value = UpdateUiState.ReadyToInstall("1.0.6.2", sampleRelease, "/tmp/app.apk", needsUnknownSourcePermission = true)
        composeRule.onNodeWithText("Allow Unknown App Permission").assertIsDisplayed()

        uiState.value = UpdateUiState.ReadyToInstall("1.0.6.2", sampleRelease, "/tmp/app.apk", needsUnknownSourcePermission = false)
        composeRule.onNodeWithText("Install Now").assertIsDisplayed()

        uiState.value = UpdateUiState.Installing("1.0.6.2", sampleRelease, "/tmp/app.apk")
        composeRule.onNodeWithText("Installing update…").assertIsDisplayed()
        composeRule.onNodeWithText("Install Now").assertIsDisplayed()
        composeRule.onNodeWithTag("update_primary_action_button").assertIsNotEnabled()

        uiState.value = UpdateUiState.Checking("1.0.6.2")
        composeRule.onNodeWithText("Checking for updates…").assertIsDisplayed()
        composeRule.onNodeWithText("GitHub", substring = true, ignoreCase = true).assertDoesNotExist()

        uiState.value = UpdateUiState.UpToDate("1.0.6.2", "1.0.6.2")
        composeRule.onNodeWithText("This app is up to date").assertIsDisplayed()
        composeRule.onNodeWithText("You are running the latest version.").assertIsDisplayed()
        composeRule.onNodeWithText("Version 1.0.6.2").assertIsDisplayed()
        composeRule.onNodeWithText("GitHub", substring = true, ignoreCase = true).assertDoesNotExist()

        uiState.value = UpdateUiState.Error("1.0.6.2", "Network timeout")
        composeRule.onNodeWithText(GitHubUpdateRepository.TRUSTED_GITHUB_REPO, substring = true).assertDoesNotExist()
    }

    @Test
    fun `default github repo resource and url normalization handle webapandroid-oss repo`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("webapandroid-oss/Voice-recorder-MP3", context.getString(R.string.github_repo))

        assertEquals(
            "webapandroid-oss/Voice-recorder-MP3",
            GitHubUpdateRepository.normalizeRepoSlug("github.com/webapandroid-oss/Voice-recorder-MP3")
        )
        assertEquals(
            "webapandroid-oss/Voice-recorder-MP3",
            GitHubUpdateRepository.normalizeRepoSlug("https://github.com/webapandroid-oss/Voice-recorder-MP3")
        )
        assertEquals(
            "webapandroid-oss/Voice-recorder-MP3",
            GitHubUpdateRepository.normalizeRepoSlug("https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/latest")
        )
        assertEquals(
            "webapandroid-oss/Voice-recorder-MP3",
            GitHubUpdateRepository.normalizeRepoSlug("webapandroid-oss/Voice-recorder-MP3")
        )
    }

    @Test
    fun `atom feed and expanded assets parsers extract release without github api`() {
        val atomXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <id>tag:github.com,2008:Repository/999/v1.0.5-build.30</id>
                <updated>2026-11-26T06:00:00Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/tag/v1.0.5-build.30"/>
                <title>Voice Recorder v1.0.5 (Build #30)</title>
                <content type="html">&lt;h2&gt;Voice Recorder v1.0.5&lt;/h2&gt;&lt;ul&gt;&lt;li&gt;Unlimited update check&lt;/li&gt;&lt;li&gt;&lt;code&gt;versionCode=6&lt;/code&gt;&lt;/li&gt;&lt;/ul&gt;</content>
              </entry>
            </feed>
        """.trimIndent()

        val entries = GitHubUpdateRepository.parseAtomFeedEntries(atomXml)
        assertEquals(1, entries.size)
        val entry = entries.first()
        assertEquals("v1.0.5-build.30", entry.tagName)
        assertEquals("Voice Recorder v1.0.5 (Build #30)", entry.title)
        assertTrue(entry.releaseNotes.contains("Unlimited update check"))
        assertEquals(6L, GitHubUpdateRepository.extractVersionCode(entry.releaseNotes))

        val expandedHtml = """
            <ul>
              <li>
                <a href="/webapandroid-oss/Voice-recorder-MP3/releases/download/v1.0.5-build.30/voice-recorder-v1.0.5-release.apk">
                  voice-recorder-v1.0.5-release.apk
                </a>
                <span>19.5 MB</span>
              </li>
            </ul>
        """.trimIndent()

        val assets = GitHubUpdateRepository.parseExpandedAssetsHtml(expandedHtml)
        assertEquals(1, assets.size)
        assertEquals("voice-recorder-v1.0.5-release.apk", assets.first().name)
        assertEquals(
            "https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/download/v1.0.5-build.30/voice-recorder-v1.0.5-release.apk",
            assets.first().downloadUrl
        )
        assertTrue(assets.first().sizeBytes > 19_000_000L)
    }

    @Test
    fun `update security blocks untrusted repos http links and third party download urls`() {
        assertTrue(
            GitHubUpdateRepository.isTrustedReleaseDownloadUrl(
                "https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/download/v1.0.4/voice-recorder-v1.0.4-release.apk"
            )
        )
        assertFalse(
            GitHubUpdateRepository.isTrustedReleaseDownloadUrl(
                "http://github.com/webapandroid-oss/Voice-recorder-MP3/releases/download/v1.0.4/app.apk"
            )
        )
        assertFalse(
            GitHubUpdateRepository.isTrustedReleaseDownloadUrl(
                "https://github.com/evil-hacker/Voice-recorder-MP3/releases/download/v1.0.4/app.apk"
            )
        )
        assertFalse(
            GitHubUpdateRepository.isTrustedReleaseDownloadUrl(
                "https://evil.com/webapandroid-oss/Voice-recorder-MP3/releases/download/v1.0.4/app.apk"
            )
        )
        assertFalse(
            GitHubUpdateRepository.isTrustedReleaseDownloadUrl(
                "https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/download/v1.0.4/readme.txt"
            )
        )

        assertTrue(
            GitHubUpdateRepository.isAllowedGitHubUrl(
                java.net.URL("https://github.com/webapandroid-oss/Voice-recorder-MP3/releases.atom"),
                allowAssetCdnHosts = false
            )
        )
        assertFalse(
            GitHubUpdateRepository.isAllowedGitHubUrl(
                java.net.URL("http://github.com/webapandroid-oss/Voice-recorder-MP3/releases.atom"),
                allowAssetCdnHosts = false
            )
        )
        assertFalse(
            GitHubUpdateRepository.isAllowedGitHubUrl(
                java.net.URL("https://objects.githubusercontent.com/some-asset.apk"),
                allowAssetCdnHosts = false
            )
        )
        assertTrue(
            GitHubUpdateRepository.isAllowedGitHubUrl(
                java.net.URL("https://objects.githubusercontent.com/some-asset.apk"),
                allowAssetCdnHosts = true
            )
        )
        assertFalse(
            GitHubUpdateRepository.isAllowedGitHubUrl(
                java.net.URL("https://attacker.example.com/payload.apk"),
                allowAssetCdnHosts = true
            )
        )

        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = GitHubUpdateRepository(context)
        var blocked = false
        try {
            kotlinx.coroutines.runBlocking {
                repo.checkLatestRelease("evil-hacker/malware-clone")
            }
        } catch (_: SecurityException) {
            blocked = true
        }
        assertTrue(blocked)
    }

    @Test
    fun `workflow update manifest parser extracts version size and sha256`() {
        val sampleSha = "a".repeat(64)
        val manifestJson = """
            {
              "schema_version": 1,
              "repository": "webapandroid-oss/Voice-recorder-MP3",
              "tag_name": "v1.0.5-build.42",
              "release_name": "Voice Recorder v1.0.5 (Build #42)",
              "version_name": "1.0.5",
              "version_code": 6,
              "release_notes": "Faster background update check",
              "published_at": "2026-11-26T06:00:00Z",
              "apk_asset_name": "voice-recorder-v1.0.5-release.apk",
              "apk_download_url": "https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/download/v1.0.5-build.42/voice-recorder-v1.0.5-release.apk",
              "apk_size_bytes": 21500000,
              "apk_sha256": "$sampleSha",
              "html_url": "https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/tag/v1.0.5-build.42"
            }
        """.trimIndent()

        val parsed = GitHubUpdateRepository.parseUpdateManifestJson(manifestJson)
        assertNotNull(parsed)
        assertEquals("v1.0.5-build.42", parsed!!.tagName)
        assertEquals("1.0.5", parsed.versionName)
        assertEquals(6L, parsed.versionCode)
        assertEquals(21500000L, parsed.apkSizeBytes)
        assertEquals(sampleSha, parsed.apkSha256)
        assertTrue(GitHubUpdateRepository.isTrustedReleaseDownloadUrl(parsed.apkDownloadUrl))
        assertTrue(
            GitHubUpdateRepository.isRemoteNewer(
                parsed,
                InstalledVersionInfo(versionName = "1.0.4", versionCode = 5L)
            )
        )
    }

    @Test
    fun `update check bus emission immediately surfaces update available inside app`() {
        composeRule.setContent {
            VoiceRecorderTheme {
                VoiceRecorderApp()
            }
        }
        composeRule.waitForIdle()

        val newRelease = GitHubReleaseInfo(
            tagName = "v1.0.10-build.99",
            releaseName = "Voice Recorder v1.0.10",
            versionName = "1.0.10",
            versionCode = 14L,
            releaseNotes = "Instant update available verification",
            publishedAt = "2026-12-01T06:00:00Z",
            apkAssetName = "voice-recorder-v1.0.10-release.apk",
            apkDownloadUrl = "https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/download/v1.0.10-build.99/voice-recorder-v1.0.10-release.apk",
            apkSizeBytes = 20_000_000L,
            apkSha256 = "b".repeat(64)
        )
        com.android.abdullah.voicerecorder.mp3.service.UpdateCheckEventBus.emit(newRelease)
        composeRule.waitForIdle()

        // Immediately opens Update Available screen when idle
        composeRule.onNodeWithTag("update_release_title").assertIsDisplayed()
        composeRule.onNodeWithTag("update_back_button").performClick()
        composeRule.waitForIdle()

        // After dismissing, in-app Update Available banner stays visible inside main screen
        composeRule.onNodeWithTag("in_app_update_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Update available • Version 1.0.10").assertIsDisplayed()
        composeRule.onNodeWithTag("in_app_update_banner_button").assertIsDisplayed()
    }

    @Test
    fun `quality settings sheet exposes new bitrates and sample rates`() {
        val selectedConfig = androidx.compose.runtime.mutableStateOf(RecordingQualityConfig())
        composeRule.setContent {
            VoiceRecorderTheme {
                QualitySettingsSheet(
                    config = selectedConfig.value,
                    isRecordingActive = false,
                    onBitrateSelected = { selectedConfig.value = selectedConfig.value.copy(bitrate = it) },
                    onSampleRateSelected = { selectedConfig.value = selectedConfig.value.copy(sampleRate = it) },
                    onChannelModeSelected = { selectedConfig.value = selectedConfig.value.copy(channelMode = it) },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("bitrate_48").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(Mp3Bitrate.KBPS_48, selectedConfig.value.bitrate)
        composeRule.onNodeWithTag("bitrate_64").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bitrate_160").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bitrate_256").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(Mp3Bitrate.KBPS_256, selectedConfig.value.bitrate)

        composeRule.onNodeWithTag("samplerate_8000").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("samplerate_16000").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(Mp3SampleRate.HZ_16000, selectedConfig.value.sampleRate)
        composeRule.onNodeWithTag("samplerate_32000").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(Mp3SampleRate.HZ_32000, selectedConfig.value.sampleRate)
    }

    @Test
    fun `interview mode appears in settings dropdown and more options only when multiple built-in mics exist`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = VoiceRecorderViewModel(app)
        vm.setBuiltInMicCountForTest(1)

        composeRule.setContent {
            VoiceRecorderTheme {
                VoiceRecorderApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        // Single built-in mic: hidden in More Options and hidden in Settings
        composeRule.onNodeWithTag("more_options_button").performClick()
        composeRule.onNodeWithTag("menu_interview_mode").assertDoesNotExist()
        composeRule.onNodeWithTag("menu_settings").performClick()
        composeRule.onNodeWithTag("settings_mic_mode_option").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_back_button").performClick()

        // Dual built-in mics: visible in More Options as radio button and in Settings as Mode dropdown
        vm.setBuiltInMicCountForTest(2)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("more_options_button").performClick()
        composeRule.onNodeWithTag("menu_interview_mode").assertIsDisplayed().assertIsNotSelected()
        composeRule.onNodeWithTag("menu_interview_mode").performClick()
        composeRule.waitForIdle()
        assertEquals(RecordingMicMode.INTERVIEW, vm.audioSettings.value.micMode)

        composeRule.onNodeWithTag("more_options_button").performClick()
        composeRule.onNodeWithTag("menu_interview_mode").assertIsSelected()
        composeRule.onNodeWithTag("menu_settings").performClick()

        composeRule.onNodeWithTag("settings_mic_mode_option").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Interview Mode").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_mic_mode_option").performClick()
        composeRule.onNodeWithTag("settings_mic_mode_dropdown").assertIsDisplayed()
        composeRule.onNodeWithTag("mic_mode_option_standard").performClick()
        composeRule.waitForIdle()
        assertEquals(RecordingMicMode.STANDARD, vm.audioSettings.value.micMode)
    }

    @Test
    fun `settings audio switches default to on and toggle cleanly`() {
        val audioSettings = androidx.compose.runtime.mutableStateOf(RecordingAudioSettings())
        composeRule.setContent {
            VoiceRecorderTheme {
                SettingsScreen(
                    appTheme = AppThemeMode.DARK,
                    qualityConfig = RecordingQualityConfig(),
                    audioSettings = audioSettings.value,
                    hasMultipleBuiltInMics = true,
                    isRecordingActive = false,
                    storageLocation = StorageLocation.INTERNAL,
                    hasSdCard = false,
                    onThemeSelected = {},
                    onOpenQualitySettings = {},
                    onMicModeSelected = { audioSettings.value = audioSettings.value.copy(micMode = it) },
                    onNoiseReductionChanged = {
                        audioSettings.value = audioSettings.value.copy(noiseReductionEnabled = it)
                    },
                    onNoiseCancellingChanged = {
                        audioSettings.value = audioSettings.value.copy(noiseCancellingEnabled = it)
                    },
                    onPauseOnTalkBackSpeechChanged = {
                        audioSettings.value = audioSettings.value.copy(pauseOnTalkBackSpeech = it)
                    },
                    onOpenGitHubSource = {},
                    onSwitchToSdCard = {},
                    onSwitchToInternalStorage = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        assertTrue(audioSettings.value.noiseReductionEnabled)
        assertTrue(audioSettings.value.noiseCancellingEnabled)
        assertTrue(audioSettings.value.pauseOnTalkBackSpeech)

        composeRule.onNodeWithTag("settings_noise_reduction_row").performScrollTo().assertIsOn()
        composeRule.onNodeWithTag("settings_noise_reduction_switch", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("settings_noise_reduction_row").performClick()
        assertFalse(audioSettings.value.noiseReductionEnabled)
        composeRule.onNodeWithTag("settings_noise_reduction_row").assertIsOff()

        composeRule.onNodeWithTag("settings_noise_cancelling_row").performScrollTo().assertIsOn()
        composeRule.onNodeWithTag("settings_noise_cancelling_switch", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("settings_noise_cancelling_row").performClick()
        assertFalse(audioSettings.value.noiseCancellingEnabled)
        composeRule.onNodeWithTag("settings_noise_cancelling_row").assertIsOff()

        composeRule.onNodeWithText("Speak TalkBack sound while recording").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_talkback_pause_row").assertIsOn()
        composeRule.onNodeWithTag("settings_talkback_pause_switch", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("settings_talkback_pause_row").performClick()
        assertFalse(audioSettings.value.pauseOnTalkBackSpeech)
        composeRule.onNodeWithTag("settings_talkback_pause_row").assertIsOff()
    }

    @Test
    fun `talkback pause coordinator auto pauses and resumes without overriding manual pause`() {
        var pausedFlag = false
        var pausedByTalkBackFlag = false
        val coordinator = TalkBackPauseCoordinator(
            onApplyPause = { byTalkBack ->
                pausedFlag = true
                pausedByTalkBackFlag = byTalkBack
            },
            onApplyResume = {
                pausedFlag = false
                pausedByTalkBackFlag = false
            }
        )

        coordinator.startSession(pauseOnTalkBack = true)
        assertTrue(coordinator.onTalkBackSpeakingStarted())
        assertTrue(pausedFlag)
        assertTrue(pausedByTalkBackFlag)

        assertTrue(coordinator.onTalkBackSpeakingStopped())
        assertFalse(pausedFlag)
        assertFalse(pausedByTalkBackFlag)

        // Manual pause must stay paused even if TalkBack speaks and stops
        assertTrue(coordinator.manualPause())
        assertTrue(pausedFlag)
        assertFalse(pausedByTalkBackFlag)
        assertFalse(coordinator.onTalkBackSpeakingStarted())
        assertFalse(coordinator.onTalkBackSpeakingStopped())
        assertTrue(pausedFlag)

        assertTrue(coordinator.manualResume())
        assertFalse(pausedFlag)

        // Disabling TalkBack pause while auto-paused resumes cleanly
        assertTrue(coordinator.onTalkBackSpeakingStarted())
        assertTrue(pausedFlag)
        assertTrue(coordinator.setPauseOnTalkBackEnabled(false))
        assertFalse(pausedFlag)
    }

    private fun awaitJobAndPumpMainLooper(job: kotlinx.coroutines.Job) {
        val deadline = System.currentTimeMillis() + 8000L
        while (!job.isCompleted && System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue("Timed out waiting for coroutine job", job.isCompleted)
    }

    @Test
    fun `sd card prompt appears once per insertion and resets only after removal`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val fakeSdCard = SdCardInfo(
            uuid = "1A2B-3C4D",
            mediaStoreVolumeName = "1a2b-3c4d",
            displayName = "Portable SD",
            directoryPath = "/storage/1A2B-3C4D"
        )

        var mounted: SdCardInfo? = fakeSdCard
        VoiceRecorderViewModel.defaultSdCardDetectorForTest = { mounted }
        var vmFirstLaunch: VoiceRecorderViewModel? = null
        var vmSecondLaunch: VoiceRecorderViewModel? = null
        try {
            val settingsRepo = SettingsRepository(app)
            awaitJobAndPumpMainLooper(
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    settingsRepo.updateStorageLocation(StorageLocation.INTERNAL)
                    settingsRepo.updateLastPromptedSdCardKey(null)
                }
            )

            vmFirstLaunch = VoiceRecorderViewModel(app)
            awaitJobAndPumpMainLooper(vmFirstLaunch.refreshSdCardStatusForTest(promptIfNeeded = true))
            assertTrue(vmFirstLaunch.showSdCardPrompt.value)
            vmFirstLaunch.dismissSdCardPrompt()
            assertFalse(vmFirstLaunch.showSdCardPrompt.value)
            vmFirstLaunch.clearForTest()
            vmFirstLaunch = null

            // Reopening app while same SD card stays mounted must NOT re-prompt
            vmSecondLaunch = VoiceRecorderViewModel(app)
            awaitJobAndPumpMainLooper(vmSecondLaunch.refreshSdCardStatusForTest(promptIfNeeded = true))
            assertFalse(vmSecondLaunch.showSdCardPrompt.value)

            // Removing SD card clears persisted prompt key
            mounted = null
            awaitJobAndPumpMainLooper(vmSecondLaunch.refreshSdCardStatusForTest(promptIfNeeded = false))
            assertFalse(vmSecondLaunch.showSdCardPrompt.value)

            // Re-inserting SD card prompts once again
            mounted = fakeSdCard
            awaitJobAndPumpMainLooper(vmSecondLaunch.refreshSdCardStatusForTest(promptIfNeeded = true))
            assertTrue(vmSecondLaunch.showSdCardPrompt.value)
        } finally {
            vmFirstLaunch?.clearForTest()
            vmSecondLaunch?.clearForTest()
            VoiceRecorderViewModel.defaultSdCardDetectorForTest = null
        }
    }

    @Test
    fun `removing sd card automatically switches storage location back to internal storage`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        VoiceRecorderViewModel.defaultSdCardDetectorForTest = { null }
        var vm: VoiceRecorderViewModel? = null
        try {
            val settingsRepo = SettingsRepository(app)
            awaitJobAndPumpMainLooper(
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    settingsRepo.updateStorageLocation(StorageLocation.SD_CARD)
                }
            )

            vm = VoiceRecorderViewModel(app)
            awaitJobAndPumpMainLooper(vm.refreshSdCardStatusForTest(promptIfNeeded = false))
            assertEquals(StorageLocation.INTERNAL, vm.storageLocation.value)
        } finally {
            vm?.clearForTest()
            VoiceRecorderViewModel.defaultSdCardDetectorForTest = null
        }

        // SettingsScreen also shows Internal Storage (never stale SD Card) when no SD card is mounted
        composeRule.setContent {
            VoiceRecorderTheme {
                SettingsScreen(
                    appTheme = AppThemeMode.DARK,
                    qualityConfig = RecordingQualityConfig(),
                    audioSettings = RecordingAudioSettings(),
                    hasMultipleBuiltInMics = false,
                    isRecordingActive = false,
                    storageLocation = StorageLocation.SD_CARD,
                    hasSdCard = false,
                    onThemeSelected = {},
                    onOpenQualitySettings = {},
                    onOpenGitHubSource = {},
                    onSwitchToSdCard = {},
                    onSwitchToInternalStorage = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_storage_option").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Internal Storage").assertIsDisplayed()
        composeRule.onNodeWithText("SD Card").assertDoesNotExist()
    }

    @Test
    fun `interview mode audio preprocessor preserves vocal clarity while reducing steady noise`() {
        val processor = AudioPreProcessor()
        val sampleRate = 44100

        // 1. Speech-band 1000 Hz sine wave (~ -15 dBFS) must remain clear and unchopped
        val speechCount = sampleRate / 5 // 200 ms
        val speechSamples = ShortArray(speechCount) { i ->
            (6000.0 * kotlin.math.sin(2.0 * Math.PI * 1000.0 * i / sampleRate)).toInt().toShort()
        }
        val inputSpeechRms = kotlin.math.sqrt(speechSamples.map { it.toDouble() * it }.average())

        processor.processPcm16InPlace(
            samples = speechSamples,
            sampleCount = speechCount,
            channels = 1,
            sampleRateHz = sampleRate,
            isInterviewMode = true,
            noiseReductionEnabled = true,
            noiseCancellingEnabled = true
        )
        val outputSpeechRms = kotlin.math.sqrt(speechSamples.map { it.toDouble() * it }.average())
        assertTrue(
            "Expected vocal clarity RMS preserved (>= 90% of input), was $outputSpeechRms vs $inputSpeechRms",
            outputSpeechRms >= inputSpeechRms * 0.90
        )

        // 2. After speech stops, 500 ms of low-level background hiss + 40 Hz rumble should attenuate smoothly
        val noiseProcessor = AudioPreProcessor()
        val noiseCount = sampleRate / 2 // 500 ms
        val noiseSamples = ShortArray(noiseCount) { i ->
            val rumble = 120.0 * kotlin.math.sin(2.0 * Math.PI * 40.0 * i / sampleRate)
            val hiss = if (i % 2 == 0) 30.0 else -30.0
            (rumble + hiss).toInt().toShort()
        }
        val inputNoiseRms = kotlin.math.sqrt(noiseSamples.map { it.toDouble() * it }.average())
        noiseProcessor.processPcm16InPlace(
            samples = noiseSamples,
            sampleCount = noiseCount,
            channels = 1,
            sampleRateHz = sampleRate,
            isInterviewMode = true,
            noiseReductionEnabled = true,
            noiseCancellingEnabled = true
        )
        // Measure tail after smooth release settles
        val tail = noiseSamples.sliceArray((noiseCount / 2) until noiseCount)
        val outputTailRms = kotlin.math.sqrt(tail.map { it.toDouble() * it }.average())
        assertTrue(
            "Expected Interview Mode to attenuate low rumble/hiss smoothly, tail=$outputTailRms vs in=$inputNoiseRms",
            outputTailRms < inputNoiseRms * 0.70
        )
    }

    @Test
    fun `redesigned settings screen renders all six sections with expected items`() {
        composeRule.setContent {
            VoiceRecorderTheme {
                SettingsScreen(
                    appTheme = AppThemeMode.DARK,
                    qualityConfig = RecordingQualityConfig(),
                    audioSettings = RecordingAudioSettings(),
                    hasMultipleBuiltInMics = true,
                    isRecordingActive = false,
                    storageLocation = StorageLocation.INTERNAL,
                    hasSdCard = false,
                    onThemeSelected = {},
                    onOpenQualitySettings = {},
                    onOpenGitHubSource = {},
                    onSwitchToSdCard = {},
                    onSwitchToInternalStorage = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        val isHeading = SemanticsMatcher.expectValue(SemanticsProperties.Heading, Unit)

        composeRule.onNodeWithTag("settings_section_appearance").performScrollTo().assertIsDisplayed().assert(isHeading)
        composeRule.onNodeWithText("Appearance").assertIsDisplayed().assert(isHeading)
        composeRule.onNodeWithTag("settings_theme_option").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("settings_section_recording").performScrollTo().assertIsDisplayed().assert(isHeading)
        composeRule.onNodeWithText("Recording").assertIsDisplayed().assert(isHeading)
        composeRule.onNodeWithTag("settings_quality_option").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_storage_option").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_recording_format_option").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("M4A (AAC) — Automatic on Internal Storage").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_section_audio_preferences").performScrollTo().assertIsDisplayed().assert(isHeading)
        composeRule.onNodeWithText("Audio Preferences").assertIsDisplayed().assert(isHeading)
        composeRule.onNodeWithTag("settings_noise_reduction_row").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_noise_cancelling_row").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("settings_section_talkback").performScrollTo().assertIsDisplayed().assert(isHeading)
        composeRule.onNodeWithText("Record with TalkBack Speech").assertIsDisplayed().assert(isHeading)
        composeRule.onNodeWithTag("settings_talkback_pause_row").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("settings_section_mode").performScrollTo().assertIsDisplayed().assert(isHeading)
        composeRule.onNodeWithText("Mode Settings").assertIsDisplayed().assert(isHeading)
        composeRule.onNodeWithTag("settings_mic_mode_option").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("settings_section_other").performScrollTo().assertIsDisplayed().assert(isHeading)
        composeRule.onNodeWithText("Other Options").assertIsDisplayed().assert(isHeading)
        composeRule.onNodeWithTag("settings_github_option").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `talkback detector catches both accessibility speech and sound feedback earcons`() {
        // Direct accessibility usage always detected
        assertTrue(
            isTalkBackAudioPlayback(
                usage = AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY,
                contentType = AudioAttributes.CONTENT_TYPE_SPEECH,
                accessibilityActive = false
            )
        )
        // TalkBack SoundPool earcons (USAGE_ASSISTANCE_SONIFICATION & USAGE_MEDIA + CONTENT_TYPE_SONIFICATION) detected when accessibility is active
        assertTrue(
            isTalkBackAudioPlayback(
                usage = AudioAttributes.USAGE_ASSISTANCE_SONIFICATION,
                contentType = AudioAttributes.CONTENT_TYPE_SONIFICATION,
                accessibilityActive = true
            )
        )
        assertTrue(
            isTalkBackAudioPlayback(
                usage = AudioAttributes.USAGE_MEDIA,
                contentType = AudioAttributes.CONTENT_TYPE_SONIFICATION,
                accessibilityActive = true
            )
        )
        assertTrue(
            isTalkBackAudioPlayback(
                usage = AudioAttributes.USAGE_ASSISTANT,
                contentType = AudioAttributes.CONTENT_TYPE_SPEECH,
                accessibilityActive = true
            )
        )
        // Regular sonification when TalkBack/accessibility is off must NOT trigger pause
        assertFalse(
            isTalkBackAudioPlayback(
                usage = AudioAttributes.USAGE_ASSISTANCE_SONIFICATION,
                contentType = AudioAttributes.CONTENT_TYPE_SONIFICATION,
                accessibilityActive = false
            )
        )
        assertFalse(
            isTalkBackAudioPlayback(
                usage = AudioAttributes.USAGE_MEDIA,
                contentType = AudioAttributes.CONTENT_TYPE_SONIFICATION,
                accessibilityActive = false
            )
        )
        // Media music playback is unrelated to TalkBack even when accessibility is active
        assertFalse(
            isTalkBackAudioPlayback(
                usage = AudioAttributes.USAGE_MEDIA,
                contentType = AudioAttributes.CONTENT_TYPE_MUSIC,
                accessibilityActive = true
            )
        )
    }

    @Test
    fun `pcm lookahead buffer retroactively discards talkback earcon chunks before mp3 encode`() {
        val buffer = PcmLookaheadBuffer(maxBufferedChunks = 15)
        val gen0 = buffer.currentGeneration()

        val cleanChunks = (1..15).map { idx -> shortArrayOf(idx.toShort(), (idx * 2).toShort()) }
        cleanChunks.forEach { chunk ->
            assertNull(buffer.pushOrEmit(chunk, chunk.size, gen0))
        }

        // 16th chunk pushes oldest clean chunk #1 out to encoder
        val earcon = shortArrayOf(9000, -9000)
        val emitted = buffer.pushOrEmit(earcon, earcon.size, gen0)
        assertNotNull(emitted)
        assertEquals(1.toShort(), emitted!![0])

        // TalkBack earcon fires -> clears all 15 buffered chunks (300 ms lookahead) and bumps generation
        val dropped = buffer.clearAndBumpGeneration()
        assertEquals(15, dropped)

        // Any in-flight chunk read under old gen0 is rejected even after clear
        assertNull(buffer.pushOrEmit(earcon, earcon.size, gen0))
        assertTrue(buffer.drainAll().isEmpty())

        // After resume under new generation, clean chunks encode and drain properly on stop
        val gen1 = buffer.currentGeneration()
        val cleanAfterResume = shortArrayOf(111, 222)
        assertNull(buffer.pushOrEmit(cleanAfterResume, cleanAfterResume.size, gen1))
        val drained = buffer.drainAll()
        assertEquals(1, drained.size)
        assertEquals(111.toShort(), drained[0][0])
    }

    @Test
    fun `record screen finalizing badge dynamically reflects m4a and mp3 formats`() {
        val state = androidx.compose.runtime.mutableStateOf(
            LiveRecordingState(
                status = RecorderStatus.FINALIZING,
                activeFileName = "Voice_test.m4a",
                encodedBytes = 4096L,
                audioFormat = RecordingAudioFormat.M4A
            )
        )
        composeRule.setContent {
            VoiceRecorderTheme {
                RecordScreen(
                    liveState = state.value,
                    draftTitle = "",
                    onDraftTitleChange = {},
                    onStartRecording = {},
                    onPauseRecording = {},
                    onResumeRecording = {},
                    onStopAndSave = {},
                    onDiscard = {}
                )
            }
        }
        composeRule.onNodeWithTag("recording_status_badge").assertTextEquals("M4A")
        composeRule.onNodeWithTag("waveform_status_label").assertTextEquals("M4A")
        composeRule.onNodeWithText("Voice_test.m4a").assertIsDisplayed()

        state.value = state.value.copy(
            activeFileName = "Voice_test.mp3",
            audioFormat = RecordingAudioFormat.MP3
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recording_status_badge").assertTextEquals("MP3")
        composeRule.onNodeWithTag("waveform_status_label").assertTextEquals("MP3")
        composeRule.onNodeWithText("Voice_test.mp3").assertIsDisplayed()
    }

    @Test
    fun `android tv manifest declares leanback banner and optional hardware features`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        val appInfo = context.applicationInfo
        assertTrue(appInfo.banner != 0)

        val pkgInfo = pm.getPackageInfo(
            context.packageName,
            PackageManager.GET_CONFIGURATIONS or PackageManager.GET_ACTIVITIES
        )
        val features = pkgInfo.reqFeatures?.associate { it.name to it.flags }.orEmpty()
        assertTrue(features.containsKey(PackageManager.FEATURE_TOUCHSCREEN))
        assertTrue(features.containsKey(PackageManager.FEATURE_LEANBACK))
        assertTrue(features.containsKey(PackageManager.FEATURE_MICROPHONE))

        val leanbackIntent = android.content.Intent(android.content.Intent.ACTION_MAIN).apply {
            addCategory(android.content.Intent.CATEGORY_LEANBACK_LAUNCHER)
            setPackage(context.packageName)
        }
        val resolved = pm.queryIntentActivities(leanbackIntent, 0)
        assertTrue("Expected LEANBACK_LAUNCHER activity", resolved.isNotEmpty())
    }

    @Test
    @Config(qualifiers = "television")
    fun `television resource qualifier inflates tv_recording_layout xml cleanly`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val tvConfig = Configuration(baseContext.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_TYPE_MASK.inv()) or Configuration.UI_MODE_TYPE_TELEVISION
        }
        val tvContext = baseContext.createConfigurationContext(tvConfig)
        val root = LayoutInflater.from(tvContext).inflate(
            R.layout.tv_recording_layout,
            FrameLayout(tvContext),
            false
        )
        assertNotNull(root.findViewById(R.id.tv_header_title))
        assertNotNull(root.findViewById(R.id.tv_more_options_button))
        assertNotNull(root.findViewById(R.id.tv_tab_record))
        assertNotNull(root.findViewById(R.id.tv_tab_library))
        assertNotNull(root.findViewById(R.id.tv_record_button))
        assertNotNull(root.findViewById(R.id.tv_pause_resume_button))
        assertNotNull(root.findViewById(R.id.tv_save_button))
        assertNotNull(root.findViewById(R.id.tv_discard_button))
    }

    @Test
    fun `tv dpad flow auto-selects tabs focuses pause on record start and navigates save header more options`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.POST_NOTIFICATIONS
        )
        val status = androidx.compose.runtime.mutableStateOf(RecorderStatus.IDLE)
        val tvRefs = com.android.abdullah.voicerecorder.mp3.ui.components.TvNavFocusRefs()

        composeRule.setContent {
            VoiceRecorderTheme {
                val state = LiveRecordingState(status = status.value)
                androidx.compose.foundation.layout.Column {
                    RecordScreen(
                        liveState = state,
                        draftTitle = "",
                        onDraftTitleChange = {},
                        onStartRecording = { status.value = RecorderStatus.RECORDING },
                        onPauseRecording = { status.value = RecorderStatus.PAUSED },
                        onResumeRecording = { status.value = RecorderStatus.RECORDING },
                        onStopAndSave = { status.value = RecorderStatus.IDLE },
                        onDiscard = { status.value = RecorderStatus.IDLE },
                        isTv = true,
                        tvRefs = tvRefs
                    )
                }
            }
        }

        composeRule.runOnIdle { tvRefs.recordButton.requestFocus() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("primary_record_button").assertIsFocused()

        // Pressing OK (DirectionCenter / Enter) starts recording -> Pause auto-focused in same spot
        composeRule.onNodeWithTag("primary_record_button").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Pause").assertIsDisplayed()
        composeRule.onNodeWithTag("primary_record_button").assertIsFocused()

        // Pressing OK on Pause switches to Resume and keeps focus
        composeRule.onNodeWithTag("primary_record_button").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Resume").assertIsDisplayed()
        composeRule.onNodeWithTag("primary_record_button").assertIsFocused()

        // Pressing Right moves focus from Pause/Resume to Save
        composeRule.onNodeWithTag("primary_record_button").performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stop_save_button").assertIsFocused()
    }

    @Test
    fun `tv app shell auto-selects tabs on focus jumps down to record and handles header to more options`() {
        composeRule.setContent {
            VoiceRecorderTheme {
                VoiceRecorderApp(isTv = true)
            }
        }
        composeRule.waitForIdle()

        // TV starts focused on Record tab -> pressing Down jumps straight to Record button
        composeRule.onNodeWithTag("nav_record_tab").assertIsFocused()
        composeRule.onNodeWithTag("nav_record_tab").performKeyInput {
            pressKey(Key.DirectionDown)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("primary_record_button").assertIsFocused()

        // Pressing Left from Record focuses Voice Recorder header; Right from header focuses More Options
        composeRule.onNodeWithTag("primary_record_button").performKeyInput {
            pressKey(Key.DirectionLeft)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_header_title").assertIsFocused()

        composeRule.onNodeWithTag("app_header_title").performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("more_options_button").assertIsFocused()

        // Down from More Options focuses Recordings tab and auto-selects Library without pressing OK
        composeRule.onNodeWithTag("more_options_button").performKeyInput {
            pressKey(Key.DirectionDown)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_library_tab").assertIsFocused().assertIsSelected()
        composeRule.onNodeWithTag("library_search_input").assertIsDisplayed()

        // Left returns focus to Record tab and auto-selects Record without pressing OK
        composeRule.onNodeWithTag("nav_library_tab").performKeyInput {
            pressKey(Key.DirectionLeft)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_record_tab").assertIsFocused().assertIsSelected()
        composeRule.onNodeWithTag("primary_record_button").assertIsDisplayed()
    }

    @Test
    fun `tv library playback supports media keys and left right skip`() {
        val sample = com.android.abdullah.voicerecorder.mp3.model.Mp3Recording(
            id = "rec_1",
            displayName = "TV_Memo",
            fileName = "TV_Memo.mp3",
            filePath = "/tmp/TV_Memo.mp3",
            durationMs = 60_000L,
            sizeBytes = 512_000L,
            createdAtMillis = 1_700_000_000_000L,
            storageLocation = StorageLocation.SD_CARD
        )
        var toggledCount = 0
        val skippedDeltas = mutableListOf<Long>()

        val firstPlayFocus = androidx.compose.ui.focus.FocusRequester()

        composeRule.setContent {
            VoiceRecorderTheme {
                com.android.abdullah.voicerecorder.mp3.ui.screens.LibraryScreen(
                    recordings = listOf(sample),
                    searchQuery = "",
                    sortOrder = com.android.abdullah.voicerecorder.mp3.model.SortOrder.NEWEST,
                    playbackState = com.android.abdullah.voicerecorder.mp3.model.PlaybackState(
                        activeRecordingId = sample.id,
                        isPlaying = true,
                        positionMs = 15_000L,
                        durationMs = 60_000L
                    ),
                    onSearchQueryChange = {},
                    onSortOrderChange = {},
                    onTogglePlay = { toggledCount++ },
                    onSeekTo = {},
                    onSkipBy = { skippedDeltas.add(it) },
                    onCycleSpeed = {},
                    onRename = { _, _ -> },
                    onShare = {},
                    onExport = {},
                    onDelete = {},
                    isTv = true,
                    tvFirstTargetFocusRequester = firstPlayFocus
                )
            }
        }

        composeRule.runOnIdle { firstPlayFocus.requestFocus() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("play_button_TV_Memo.mp3").assertIsFocused().performKeyInput {
            pressKey(Key.MediaPlayPause)
            pressKey(Key.DirectionDown)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("playback_slider_TV_Memo.mp3").assertIsFocused().performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionLeft)
        }
        composeRule.waitForIdle()
        assertEquals(1, toggledCount)
        assertEquals(listOf(10_000L, -10_000L), skippedDeltas)
    }

    @Test
    fun `tv settings display usb drive wording when removable drive is selected`() {
        composeRule.setContent {
            VoiceRecorderTheme {
                SettingsScreen(
                    appTheme = AppThemeMode.DARK,
                    qualityConfig = RecordingQualityConfig(),
                    storageLocation = StorageLocation.SD_CARD,
                    hasSdCard = true,
                    onThemeSelected = {},
                    onOpenQualitySettings = {},
                    onOpenGitHubSource = {},
                    onSwitchToSdCard = {},
                    onSwitchToInternalStorage = {},
                    onBack = {},
                    isTv = true
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_storage_option").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("USB Drive").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_recording_format_option").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("MP3 (LAME) — Automatic on USB Drive").assertIsDisplayed()
    }

    @Test
    fun `split update manifest json isolates 64bit and 32bit download streams`() {
        val combinedManifest = """
            {
              "schema_version": 2,
              "tag_name": "v2.0.3",
              "release_name": "Voice Recorder v2.0.3",
              "version_name": "2.0.3",
              "version_code": 17,
              "release_notes": "Split OTA release",
              "variants": {
                "64bit": {
                  "variant_id": "64bit",
                  "apk_asset_name": "voice-recorder-v2.0.3-64bit-release.apk",
                  "apk_download_url": "https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/download/v2.0.3/voice-recorder-v2.0.3-64bit-release.apk",
                  "apk_size_bytes": 12345678
                },
                "32bit": {
                  "variant_id": "32bit",
                  "apk_asset_name": "voice-recorder-v2.0.3-32bit-release.apk",
                  "apk_download_url": "https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/download/v2.0.3/voice-recorder-v2.0.3-32bit-release.apk",
                  "apk_size_bytes": 11223344
                }
              }
            }
        """.trimIndent()

        val release64 = GitHubUpdateRepository.parseUpdateManifestJson(
            combinedManifest,
            com.android.abdullah.voicerecorder.mp3.model.ApkVariant.BIT_64
        )
        val release32 = GitHubUpdateRepository.parseUpdateManifestJson(
            combinedManifest,
            com.android.abdullah.voicerecorder.mp3.model.ApkVariant.BIT_32
        )
        assertEquals("voice-recorder-v2.0.3-64bit-release.apk", release64?.apkAssetName)
        assertEquals("64bit", release64?.variantId)
        assertEquals("voice-recorder-v2.0.3-32bit-release.apk", release32?.apkAssetName)
        assertEquals("32bit", release32?.variantId)

        val stream64Manifest = """
            {
              "schema_version": 2,
              "tag_name": "v2.0.3",
              "version_name": "2.0.3",
              "version_code": 17,
              "variant_id": "64bit",
              "apk_asset_name": "voice-recorder-v2.0.3-64bit-release.apk",
              "apk_download_url": "https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/download/v2.0.3/voice-recorder-v2.0.3-64bit-release.apk",
              "apk_size_bytes": 12345678
            }
        """.trimIndent()
        assertEquals(
            "voice-recorder-v2.0.3-64bit-release.apk",
            GitHubUpdateRepository.parseUpdateManifestJson(
                stream64Manifest,
                com.android.abdullah.voicerecorder.mp3.model.ApkVariant.BIT_64
            )?.apkAssetName
        )
        assertNull(
            GitHubUpdateRepository.parseUpdateManifestJson(
                stream64Manifest,
                com.android.abdullah.voicerecorder.mp3.model.ApkVariant.BIT_32
            )
        )
    }
}

