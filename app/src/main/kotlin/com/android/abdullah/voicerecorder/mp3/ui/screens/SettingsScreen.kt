package com.android.abdullah.voicerecorder.mp3.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.HearingDisabled
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.abdullah.voicerecorder.mp3.R
import com.android.abdullah.voicerecorder.mp3.model.AppThemeMode
import com.android.abdullah.voicerecorder.mp3.model.RecordingAudioSettings
import com.android.abdullah.voicerecorder.mp3.model.RecordingMicMode
import com.android.abdullah.voicerecorder.mp3.model.RecordingQualityConfig
import com.android.abdullah.voicerecorder.mp3.model.StorageLocation
import com.android.abdullah.voicerecorder.mp3.ui.components.tvFocusHighlight

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    appTheme: AppThemeMode,
    qualityConfig: RecordingQualityConfig,
    audioSettings: RecordingAudioSettings = RecordingAudioSettings(),
    hasMultipleBuiltInMics: Boolean = false,
    isRecordingActive: Boolean = false,
    storageLocation: StorageLocation,
    hasSdCard: Boolean,
    onThemeSelected: (AppThemeMode) -> Unit,
    onOpenQualitySettings: () -> Unit,
    onMicModeSelected: (RecordingMicMode) -> Unit = {},
    onNoiseReductionChanged: (Boolean) -> Unit = {},
    onNoiseCancellingChanged: (Boolean) -> Unit = {},
    onPauseOnTalkBackSpeechChanged: (Boolean) -> Unit = {},
    onOpenGitHubSource: () -> Unit,
    onSwitchToSdCard: () -> Unit,
    onSwitchToInternalStorage: () -> Unit,
    onBack: () -> Unit,
    isTv: Boolean = false,
    modifier: Modifier = Modifier
) {
    var showThemeDialog by rememberSaveable { mutableStateOf(false) }
    var micModeMenuExpanded by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_screen_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .tvFocusHighlight(enabled = isTv, shape = CircleShape)
                            .testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // 1. Appearance Section
                SettingsSection(
                    title = stringResource(R.string.settings_section_appearance),
                    accentColor = MaterialTheme.colorScheme.secondary,
                    headerTag = "settings_section_appearance"
                ) {
                    SettingsRowItem(
                        icon = Icons.Outlined.Palette,
                        iconTint = MaterialTheme.colorScheme.secondary,
                        iconContainerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                        title = stringResource(R.string.settings_theme_title),
                        subtitle = stringResource(
                            if (appTheme == AppThemeMode.LIGHT) R.string.theme_light else R.string.theme_dark
                        ),
                        trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        onClick = { showThemeDialog = true },
                        modifier = Modifier
                            .tvFocusHighlight(enabled = isTv, shape = RoundedCornerShape(16.dp))
                            .testTag("settings_theme_option")
                    )
                }

                // 2. Recording Section
                SettingsSection(
                    title = stringResource(R.string.settings_section_recording),
                    accentColor = MaterialTheme.colorScheme.primary,
                    headerTag = "settings_section_recording"
                ) {
                    SettingsRowItem(
                        icon = Icons.Outlined.Tune,
                        iconTint = MaterialTheme.colorScheme.primary,
                        iconContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        title = stringResource(R.string.settings_quality_title),
                        subtitle = "${qualityConfig.bitrate.label} · ${qualityConfig.sampleRate.label} · ${qualityConfig.channelMode.label}",
                        trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        onClick = onOpenQualitySettings,
                        modifier = Modifier
                            .tvFocusHighlight(enabled = isTv, shape = RoundedCornerShape(16.dp))
                            .testTag("settings_quality_option")
                    )

                    SettingsSectionDivider()

                    val isSdCard = hasSdCard && storageLocation == StorageLocation.SD_CARD
                    SettingsRowItem(
                        icon = when {
                            isSdCard && isTv -> Icons.Outlined.Usb
                            isSdCard -> Icons.Outlined.SdCard
                            else -> Icons.Outlined.PhoneAndroid
                        },
                        iconTint = MaterialTheme.colorScheme.secondary,
                        iconContainerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                        title = stringResource(R.string.settings_storage_title),
                        subtitle = stringResource(
                            when {
                                isSdCard && isTv -> R.string.storage_usb_drive_label
                                isSdCard -> R.string.storage_sd_card_label
                                else -> R.string.storage_internal_label
                            }
                        ),
                        trailingIcon = if (hasSdCard) Icons.AutoMirrored.Filled.KeyboardArrowRight else null,
                        onClick = if (hasSdCard) {
                            { if (isSdCard) onSwitchToInternalStorage() else onSwitchToSdCard() }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .tvFocusHighlight(enabled = isTv && hasSdCard, shape = RoundedCornerShape(16.dp))
                            .testTag("settings_storage_option")
                    )

                    SettingsSectionDivider()

                    SettingsRowItem(
                        icon = Icons.Outlined.LibraryMusic,
                        iconTint = MaterialTheme.colorScheme.primary,
                        iconContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        title = stringResource(R.string.settings_recording_format_title),
                        subtitle = stringResource(
                            when {
                                isSdCard && isTv -> R.string.recording_format_usb_mp3
                                isSdCard -> R.string.recording_format_sd_mp3
                                else -> R.string.recording_format_internal_m4a
                            }
                        ),
                        trailingIcon = null,
                        onClick = null,
                        modifier = Modifier.testTag("settings_recording_format_option")
                    )
                }

                // 3. Audio Preferences Section
                SettingsSection(
                    title = stringResource(R.string.settings_section_audio_preferences),
                    accentColor = MaterialTheme.colorScheme.secondary,
                    headerTag = "settings_section_audio_preferences"
                ) {
                    SettingsSwitchRowItem(
                        icon = Icons.Outlined.GraphicEq,
                        iconTint = MaterialTheme.colorScheme.secondary,
                        iconContainerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                        title = stringResource(R.string.settings_noise_reduction_title),
                        subtitle = stringResource(R.string.settings_noise_reduction_subtitle),
                        checked = audioSettings.noiseReductionEnabled,
                        onCheckedChange = onNoiseReductionChanged,
                        rowModifier = Modifier
                            .tvFocusHighlight(enabled = isTv, shape = RoundedCornerShape(16.dp))
                            .testTag("settings_noise_reduction_row"),
                        switchTag = "settings_noise_reduction_switch"
                    )

                    SettingsSectionDivider()

                    SettingsSwitchRowItem(
                        icon = Icons.Outlined.HearingDisabled,
                        iconTint = MaterialTheme.colorScheme.primary,
                        iconContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        title = stringResource(R.string.settings_noise_cancelling_title),
                        subtitle = stringResource(R.string.settings_noise_cancelling_subtitle),
                        checked = audioSettings.noiseCancellingEnabled,
                        onCheckedChange = onNoiseCancellingChanged,
                        rowModifier = Modifier
                            .tvFocusHighlight(enabled = isTv, shape = RoundedCornerShape(16.dp))
                            .testTag("settings_noise_cancelling_row"),
                        switchTag = "settings_noise_cancelling_switch"
                    )
                }

                // 4. Record with TalkBack Speech Section
                SettingsSection(
                    title = stringResource(R.string.settings_section_talkback),
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    headerTag = "settings_section_talkback"
                ) {
                    SettingsSwitchRowItem(
                        icon = Icons.Outlined.RecordVoiceOver,
                        iconTint = MaterialTheme.colorScheme.tertiary,
                        iconContainerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
                        title = stringResource(R.string.settings_talkback_pause_title),
                        subtitle = stringResource(R.string.settings_talkback_pause_subtitle),
                        checked = audioSettings.pauseOnTalkBackSpeech,
                        onCheckedChange = onPauseOnTalkBackSpeechChanged,
                        rowModifier = Modifier
                            .tvFocusHighlight(enabled = isTv, shape = RoundedCornerShape(16.dp))
                            .testTag("settings_talkback_pause_row"),
                        switchTag = "settings_talkback_pause_switch"
                    )
                }

                // 5. Mode Settings Section (shown on multi-microphone devices)
                if (hasMultipleBuiltInMics) {
                    SettingsSection(
                        title = stringResource(R.string.settings_section_mode),
                        accentColor = MaterialTheme.colorScheme.primary,
                        headerTag = "settings_section_mode"
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            SettingsRowItem(
                                icon = Icons.Outlined.Mic,
                                iconTint = MaterialTheme.colorScheme.primary,
                                iconContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                title = stringResource(R.string.settings_mic_mode_title),
                                subtitle = stringResource(
                                    if (audioSettings.micMode == RecordingMicMode.INTERVIEW) {
                                        R.string.mic_mode_interview
                                    } else {
                                        R.string.mic_mode_standard
                                    }
                                ),
                                trailingIcon = Icons.Filled.ArrowDropDown,
                                onClick = { micModeMenuExpanded = true },
                                modifier = Modifier
                                    .tvFocusHighlight(enabled = isTv, shape = RoundedCornerShape(16.dp))
                                    .testTag("settings_mic_mode_option")
                            )
                            DropdownMenu(
                                expanded = micModeMenuExpanded,
                                onDismissRequest = { micModeMenuExpanded = false },
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.testTag("settings_mic_mode_dropdown")
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(R.string.mic_mode_standard),
                                            fontWeight = if (audioSettings.micMode == RecordingMicMode.STANDARD) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            }
                                        )
                                    },
                                    leadingIcon = {
                                        RadioButton(
                                            selected = audioSettings.micMode == RecordingMicMode.STANDARD,
                                            onClick = null
                                        )
                                    },
                                    enabled = !isRecordingActive,
                                    onClick = {
                                        micModeMenuExpanded = false
                                        onMicModeSelected(RecordingMicMode.STANDARD)
                                    },
                                    modifier = Modifier.testTag("mic_mode_option_standard")
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(R.string.mic_mode_interview),
                                            fontWeight = if (audioSettings.micMode == RecordingMicMode.INTERVIEW) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            }
                                        )
                                    },
                                    leadingIcon = {
                                        RadioButton(
                                            selected = audioSettings.micMode == RecordingMicMode.INTERVIEW,
                                            onClick = null
                                        )
                                    },
                                    enabled = !isRecordingActive,
                                    onClick = {
                                        micModeMenuExpanded = false
                                        onMicModeSelected(RecordingMicMode.INTERVIEW)
                                    },
                                    modifier = Modifier.testTag("mic_mode_option_interview")
                                )
                            }
                        }
                    }
                }

                // 6. Other Options Section
                SettingsSection(
                    title = stringResource(R.string.settings_section_other),
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    headerTag = "settings_section_other"
                ) {
                    SettingsRowItem(
                        icon = Icons.Outlined.Code,
                        iconTint = MaterialTheme.colorScheme.tertiary,
                        iconContainerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
                        title = stringResource(R.string.settings_github_title),
                        subtitle = stringResource(R.string.settings_github_subtitle),
                        trailingIcon = Icons.AutoMirrored.Outlined.OpenInNew,
                        onClick = onOpenGitHubSource,
                        modifier = Modifier
                            .tvFocusHighlight(enabled = isTv, shape = RoundedCornerShape(16.dp))
                            .testTag("settings_github_option")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = {
                Text(
                    text = stringResource(R.string.settings_theme_dialog_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeOptionChoiceRow(
                        label = stringResource(R.string.theme_light),
                        icon = Icons.Outlined.LightMode,
                        selected = appTheme == AppThemeMode.LIGHT,
                        onClick = {
                            onThemeSelected(AppThemeMode.LIGHT)
                            showThemeDialog = false
                        },
                        modifier = Modifier.testTag("theme_option_light")
                    )
                    ThemeOptionChoiceRow(
                        label = stringResource(R.string.theme_dark),
                        icon = Icons.Outlined.DarkMode,
                        selected = appTheme == AppThemeMode.DARK,
                        onClick = {
                            onThemeSelected(AppThemeMode.DARK)
                            showThemeDialog = false
                        },
                        modifier = Modifier.testTag("theme_option_dark")
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            modifier = Modifier.testTag("theme_picker_dialog")
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    accentColor: Color,
    headerTag: String,
    content: @Composable ColumnScope.() -> Unit
) {
    val sectionShape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .semantics(mergeDescendants = true) { heading() }
                .testTag(headerTag),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 4.dp, height = 16.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() }
            )
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clip(sectionShape),
            shape = sectionShape,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
            )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                content = content
            )
        }
    }
}

@Composable
private fun SettingsSectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 72.dp, end = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    )
}

@Composable
private fun SettingsIconBadge(
    icon: ImageVector,
    iconTint: Color,
    iconContainerColor: Color
) {
    Surface(
        color = iconContainerColor,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, iconTint.copy(alpha = 0.22f)),
        modifier = Modifier.size(42.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun SettingsRowItem(
    icon: ImageVector,
    iconTint: Color,
    iconContainerColor: Color,
    title: String,
    subtitle: String,
    trailingIcon: ImageVector?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .let { base ->
                if (onClick != null) base.clickable(role = Role.Button, onClick = onClick) else base
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsIconBadge(
            icon = icon,
            iconTint = iconTint,
            iconContainerColor = iconContainerColor
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SettingsSwitchRowItem(
    icon: ImageVector,
    iconTint: Color,
    iconContainerColor: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    rowModifier: Modifier = Modifier,
    switchTag: String
) {
    Row(
        modifier = rowModifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsIconBadge(
            icon = icon,
            iconTint = iconTint,
            iconContainerColor = iconContainerColor
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }

        Switch(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.testTag(switchTag)
        )
    }
}

@Composable
private fun ThemeOptionChoiceRow(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f)
        },
        border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
        } else {
            null
        },
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.RadioButton, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            RadioButton(
                selected = selected,
                onClick = null
            )
        }
    }
}
