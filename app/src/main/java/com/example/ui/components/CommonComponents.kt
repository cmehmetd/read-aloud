package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.util.Locale
import kotlin.math.abs
import com.example.R
import com.example.model.AppTab
import com.example.model.ExportProgressState
import com.example.model.LocalVoiceOption

@Composable
fun VoiceTopBar(
    selectedVoiceName: String?,
    availableVoices: List<LocalVoiceOption>,
    previewingVoiceName: String?,
    isExporting: Boolean,
    onSelectVoice: (String?) -> Unit,
    onPreviewVoice: (String) -> Unit,
    onStopPreview: () -> Unit,
    onSaveClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showVoiceDialog by remember { mutableStateOf(false) }
    val selectedDisplay = availableVoices
        .firstOrNull { it.name == selectedVoiceName }
        ?.name
        ?: stringResource(R.string.select_voice)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        DropdownBoxButton(
            label = selectedDisplay,
            onClick = { showVoiceDialog = true },
            modifier = Modifier
                .widthIn(min = 190.dp, max = 250.dp)
                .testTag("voice_selector_button")
        )

        SaveAudioButton(
            isExporting = isExporting,
            onClick = onSaveClick
        )
    }

    if (showVoiceDialog) {
        VoicePickerDialog(
            title = stringResource(R.string.label_select_voice_title),
            voices = availableVoices,
            selectedVoiceName = selectedVoiceName,
            previewingVoiceName = previewingVoiceName,
            onPreviewVoice = onPreviewVoice,
            onSelect = {
                onStopPreview()
                onSelectVoice(it)
                showVoiceDialog = false
            },
            onDismiss = {
                onStopPreview()
                showVoiceDialog = false
            }
        )
    }
}

@Composable
fun ExportProgressBanner(
    exportProgress: ExportProgressState,
    modifier: Modifier = Modifier
) {
    if (!exportProgress.isExporting) return

    val percent = (exportProgress.progress * 100).toInt().coerceIn(0, 100)
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("export_progress_banner")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = exportProgress.statusText.ifBlank { stringResource(R.string.label_exporting) },
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "%$percent",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold
                )
            }
            LinearProgressIndicator(
                progress = { exportProgress.progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.background
            )
        }
    }
}

@Composable
fun SaveAudioButton(
    isExporting: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    IconButton(
        onClick = onClick,
        enabled = !isExporting,
        modifier = modifier
            .size(48.dp)
            .testTag("save_audio_button")
    ) {
        if (isExporting) {
            CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 2.5.dp
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Save,
                contentDescription = stringResource(R.string.cd_save_audio),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp)
            )
        }
    }
}

@Composable
fun DropdownBoxButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(48.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(26.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProsodySlidersSection(
    speechRate: Float,
    speechPitch: Float,
    onRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ProsodySliderRow(
            label = stringResource(R.string.reading_speed),
            value = speechRate,
            onValueChange = onRateChange,
            testTag = "speech_rate_slider"
        )
        ProsodySliderRow(
            label = stringResource(R.string.pitch),
            value = speechPitch,
            onValueChange = onPitchChange,
            testTag = "speech_pitch_slider"
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun ProsodySliderRow(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    val isDefault = abs(value - 1.0f) < 0.01f
    val formattedValue = String.format(Locale.US, "%.2fx", value)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(0.47f)
                .minimumInteractiveComponentSize()
                .combinedClickable(
                    onClick = {},
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onValueChange(1.0f)
                    }
                )
                .padding(end = 8.dp)
                .testTag("${testTag}_label"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = formattedValue,
                color = if (isDefault) MaterialTheme.colorScheme.onSurfaceVariant else primaryColor,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.sp,
                    fontWeight = if (isDefault) FontWeight.Normal else FontWeight.Bold
                )
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 0.5f..2.0f,
            interactionSource = interactionSource,
            modifier = Modifier
                .weight(0.53f)
                .testTag(testTag),
            colors = SliderDefaults.colors(
                thumbColor = primaryColor,
                activeTrackColor = primaryColor,
                inactiveTrackColor = inactiveColor
            ),
            thumb = {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(primaryColor)
                )
            },
            track = { sliderState ->
                val fraction = ((sliderState.value - sliderState.valueRange.start) /
                    (sliderState.valueRange.endInclusive - sliderState.valueRange.start))
                    .coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(inactiveColor)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(3.dp)
                            .background(primaryColor)
                    )
                }
            }
        )
    }
}

@Composable
fun PlayStopCornerButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    IconButton(
        onClick = onClick,
        modifier = modifier
            .size(48.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = if (isPlaying) Icons.Outlined.StopCircle else Icons.Outlined.PlayCircle,
            contentDescription = stringResource(if (isPlaying) R.string.cd_stop else R.string.cd_play),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(34.dp)
        )
    }
}

@Composable
fun ReadAloudBottomBar(
    activeTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(76.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomNavIconItem(
                icon = Icons.Rounded.GraphicEq,
                contentDescription = stringResource(R.string.cd_tab_voice),
                selected = activeTab == AppTab.VOICE,
                iconSize = 40.dp,
                onClick = { onSelectTab(AppTab.VOICE) },
                testTag = "nav_tab_voice",
                modifier = Modifier.weight(1f)
            )
            BottomNavIconItem(
                icon = Icons.Outlined.Description,
                contentDescription = stringResource(R.string.cd_tab_document),
                selected = activeTab == AppTab.DOCUMENT,
                iconSize = 36.dp,
                onClick = { onSelectTab(AppTab.DOCUMENT) },
                testTag = "nav_tab_document",
                modifier = Modifier.weight(1f)
            )
            BottomNavIconItem(
                icon = Icons.Outlined.Headphones,
                contentDescription = stringResource(R.string.cd_tab_player),
                selected = activeTab == AppTab.PLAYER,
                iconSize = 36.dp,
                onClick = { onSelectTab(AppTab.PLAYER) },
                testTag = "nav_tab_player",
                modifier = Modifier.weight(1f)
            )
            BottomNavIconItem(
                icon = Icons.Outlined.Settings,
                contentDescription = stringResource(R.string.cd_tab_settings),
                selected = activeTab == AppTab.SETTINGS,
                iconSize = 38.dp,
                onClick = { onSelectTab(AppTab.SETTINGS) },
                testTag = "nav_tab_settings",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun BottomNavIconItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    selected: Boolean,
    iconSize: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(76.dp)
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun VoicePickerDialog(
    title: String,
    voices: List<LocalVoiceOption>,
    selectedVoiceName: String?,
    previewingVoiceName: String?,
    onPreviewVoice: (String) -> Unit,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val languageOptions = remember(voices) {
        voices
            .distinctBy { it.languageCode }
            .map { it.languageCode to it.languageDisplayName }
    }
    var selectedLanguageCode by remember { mutableStateOf<String?>(null) }
    var languageMenuExpanded by remember { mutableStateOf(false) }

    val filteredVoices = remember(voices, selectedLanguageCode) {
        if (selectedLanguageCode == null) voices
        else voices.filter { it.languageCode == selectedLanguageCode }
    }

    val selectedLanguageLabel = selectedLanguageCode?.let { code ->
        languageOptions.firstOrNull { it.first == code }?.second
    } ?: stringResource(R.string.label_all_languages)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))

                // Language filter dropdown row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(MaterialTheme.colorScheme.background)
                        .clickable { languageMenuExpanded = true }
                        .padding(horizontal = 12.dp)
                        .testTag("voice_language_filter_row"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.label_language_filter),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Box {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = selectedLanguageLabel,
                                color = MaterialTheme.colorScheme.onBackground,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = languageMenuExpanded,
                            onDismissRequest = { languageMenuExpanded = false },
                            modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.label_all_languages),
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                },
                                onClick = {
                                    selectedLanguageCode = null
                                    languageMenuExpanded = false
                                }
                            )
                            languageOptions.forEach { (code, displayName) ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = displayName,
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                    },
                                    onClick = {
                                        selectedLanguageCode = code
                                        languageMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (selectedLanguageCode == null) {
                        item {
                            VoiceOptionRow(
                                title = stringResource(R.string.label_system_default_voice),
                                subtitle = stringResource(R.string.label_system_default_voice_subtitle),
                                isSelected = selectedVoiceName == null,
                                isPreviewing = false,
                                showPreviewButton = false,
                                onPreviewClick = {},
                                onClick = { onSelect(null) }
                            )
                        }
                    }
                    when {
                        voices.isEmpty() -> {
                            item {
                                Text(
                                    text = stringResource(R.string.label_no_voices_found),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(vertical = 16.dp)
                                )
                            }
                        }

                        filteredVoices.isEmpty() -> {
                            item {
                                Text(
                                    text = stringResource(R.string.label_no_voices_for_language),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(vertical = 16.dp)
                                )
                            }
                        }

                        else -> {
                            items(filteredVoices, key = { it.name }) { voice ->
                                VoiceOptionRow(
                                    title = voice.name,
                                    subtitle = voice.localeLabel,
                                    isSelected = voice.name == selectedVoiceName,
                                    isPreviewing = previewingVoiceName == voice.name,
                                    showPreviewButton = true,
                                    onPreviewClick = { onPreviewVoice(voice.name) },
                                    onClick = { onSelect(voice.name) }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = stringResource(R.string.label_close),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceOptionRow(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    isPreviewing: Boolean,
    showPreviewButton: Boolean,
    onPreviewClick: () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (isSelected) MaterialTheme.colorScheme.background
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onClick)
                .padding(vertical = 6.dp)
        ) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (showPreviewButton) {
                IconButton(
                    onClick = onPreviewClick,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("preview_voice_$title")
                ) {
                    Icon(
                        imageVector = if (isPreviewing) Icons.Outlined.Stop else Icons.Outlined.VolumeUp,
                        contentDescription = stringResource(
                            if (isPreviewing) R.string.cd_stop_preview else R.string.cd_preview_voice
                        ),
                        tint = if (isPreviewing) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}
