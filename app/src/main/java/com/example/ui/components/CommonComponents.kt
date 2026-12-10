package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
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
                iconSize = 34.dp,
                onClick = { onSelectTab(AppTab.DOCUMENT) },
                testTag = "nav_tab_document",
                modifier = Modifier.weight(1f)
            )
            BottomNavIconItem(
                icon = Icons.Outlined.Movie,
                contentDescription = stringResource(R.string.cd_tab_video),
                selected = activeTab == AppTab.VIDEO,
                iconSize = 34.dp,
                onClick = { onSelectTab(AppTab.VIDEO) },
                testTag = "nav_tab_video",
                modifier = Modifier.weight(1f)
            )
            BottomNavIconItem(
                icon = Icons.Outlined.Headphones,
                contentDescription = stringResource(R.string.cd_tab_player),
                selected = activeTab == AppTab.PLAYER,
                iconSize = 34.dp,
                onClick = { onSelectTab(AppTab.PLAYER) },
                testTag = "nav_tab_player",
                modifier = Modifier.weight(1f)
            )
            BottomNavIconItem(
                icon = Icons.Outlined.Settings,
                contentDescription = stringResource(R.string.cd_tab_settings),
                selected = activeTab == AppTab.SETTINGS,
                iconSize = 36.dp,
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

fun applySsmlInsertion(
    current: TextFieldValue,
    buildSnippet: (selectedText: String?) -> String
): TextFieldValue {
    val text = current.text
    val start = current.selection.min.coerceIn(0, text.length)
    val end = current.selection.max.coerceIn(start, text.length)
    val selected = if (end > start) text.substring(start, end) else null
    val snippet = buildSnippet(selected)
    val before = text.substring(0, start)
    val after = text.substring(end)
    val needsLeadingSpace = selected == null && before.isNotEmpty() && !before.last().isWhitespace()
    val needsTrailingSpace = selected == null && after.isNotEmpty() && !after.first().isWhitespace()
    val inserted = buildString {
        if (needsLeadingSpace) append(' ')
        append(snippet)
        if (needsTrailingSpace) append(' ')
    }
    val newText = before + inserted + after
    val newCursor = before.length + inserted.length
    return TextFieldValue(
        text = newText,
        selection = TextRange(newCursor)
    )
}

private enum class SsmlPromptDialogMode {
    EMPHASIS,
    SLOW,
    FAST,
    PITCH_HIGH,
    PITCH_LOW,
    SPELL,
    ALIAS
}

@Composable
fun SsmlQuickActionBar(
    textFieldValue: TextFieldValue,
    onApplyTextFieldValue: (TextFieldValue) -> Unit,
    tagPrefix: String,
    modifier: Modifier = Modifier
) {
    var showPauseMenu by remember { mutableStateOf(false) }
    var showPitchMenu by remember { mutableStateOf(false) }
    var activeDialog by remember { mutableStateOf<SsmlPromptDialogMode?>(null) }

    val selectedText = remember(textFieldValue) {
        val t = textFieldValue.text
        val start = textFieldValue.selection.min.coerceIn(0, t.length)
        val end = textFieldValue.selection.max.coerceIn(start, t.length)
        if (end > start) t.substring(start, end) else null
    }

    fun wrapOrOpenDialog(mode: SsmlPromptDialogMode, wrap: (String) -> String) {
        val sel = selectedText?.trim()
        if (!sel.isNullOrEmpty()) {
            onApplyTextFieldValue(applySsmlInsertion(textFieldValue) { wrap(sel) })
        } else {
            activeDialog = mode
        }
    }

    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. Duraklama Ekle (dropdown menu with ready durations)
        Box {
            SsmlActionChip(
                icon = Icons.Outlined.Timer,
                label = stringResource(R.string.label_ssml_pause_add),
                onClick = { showPauseMenu = true },
                testTag = "${tagPrefix}_ssml_pause_button"
            )
            DropdownMenu(
                expanded = showPauseMenu,
                onDismissRequest = { showPauseMenu = false },
                modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                listOf(
                    stringResource(R.string.label_ssml_pause_short) to "<break time=\"500ms\"/>",
                    stringResource(R.string.label_ssml_pause_1s) to "<break time=\"1s\"/>",
                    stringResource(R.string.label_ssml_pause_2s) to "<break time=\"2s\"/>",
                    stringResource(R.string.label_ssml_pause_3s) to "<break time=\"3s\"/>"
                ).forEach { (label, tag) ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = label,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        },
                        onClick = {
                            showPauseMenu = false
                            onApplyTextFieldValue(applySsmlInsertion(textFieldValue) { tag })
                        }
                    )
                }
            }
        }

        // 2. Vurgu Ekle
        SsmlActionChip(
            icon = Icons.Outlined.RecordVoiceOver,
            label = stringResource(R.string.label_ssml_emphasis_add),
            onClick = {
                wrapOrOpenDialog(SsmlPromptDialogMode.EMPHASIS) { content ->
                    "<emphasis level=\"strong\">$content</emphasis>"
                }
            },
            testTag = "${tagPrefix}_ssml_emphasis_button"
        )

        // 3. Yavaşlat
        SsmlActionChip(
            icon = Icons.Outlined.Speed,
            label = stringResource(R.string.label_ssml_slow),
            onClick = {
                wrapOrOpenDialog(SsmlPromptDialogMode.SLOW) { content ->
                    "<prosody rate=\"slow\">$content</prosody>"
                }
            },
            testTag = "${tagPrefix}_ssml_slow_button"
        )

        // 4. Hızlandır
        SsmlActionChip(
            icon = Icons.Outlined.FastForward,
            label = stringResource(R.string.label_ssml_fast),
            onClick = {
                wrapOrOpenDialog(SsmlPromptDialogMode.FAST) { content ->
                    "<prosody rate=\"fast\">$content</prosody>"
                }
            },
            testTag = "${tagPrefix}_ssml_fast_button"
        )

        // 5. Ses Tonu
        Box {
            SsmlActionChip(
                icon = Icons.Outlined.Tune,
                label = stringResource(R.string.label_ssml_pitch),
                onClick = { showPitchMenu = true },
                testTag = "${tagPrefix}_ssml_pitch_button"
            )
            DropdownMenu(
                expanded = showPitchMenu,
                onDismissRequest = { showPitchMenu = false },
                modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.label_ssml_pitch_high),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    },
                    onClick = {
                        showPitchMenu = false
                        wrapOrOpenDialog(SsmlPromptDialogMode.PITCH_HIGH) { content ->
                            "<prosody pitch=\"+15%\">$content</prosody>"
                        }
                    }
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.label_ssml_pitch_low),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    },
                    onClick = {
                        showPitchMenu = false
                        wrapOrOpenDialog(SsmlPromptDialogMode.PITCH_LOW) { content ->
                            "<prosody pitch=\"-15%\">$content</prosody>"
                        }
                    }
                )
            }
        }

        // 6. Okunuş (Alias)
        SsmlActionChip(
            icon = Icons.Outlined.TextFields,
            label = stringResource(R.string.label_ssml_alias),
            onClick = { activeDialog = SsmlPromptDialogMode.ALIAS },
            testTag = "${tagPrefix}_ssml_alias_button"
        )

        // 7. Harf Kodla
        SsmlActionChip(
            icon = Icons.Outlined.Spellcheck,
            label = stringResource(R.string.label_ssml_spell),
            onClick = {
                wrapOrOpenDialog(SsmlPromptDialogMode.SPELL) { content ->
                    "<say-as interpret-as=\"characters\">$content</say-as>"
                }
            },
            testTag = "${tagPrefix}_ssml_spell_button"
        )
    }

    activeDialog?.let { mode ->
        if (mode == SsmlPromptDialogMode.ALIAS) {
            SsmlAliasInputDialog(
                initialWritten = selectedText.orEmpty(),
                onConfirm = { written, spoken ->
                    val safeWritten = written.trim()
                    val safeSpoken = spoken.trim()
                    if (safeWritten.isNotEmpty() && safeSpoken.isNotEmpty()) {
                        onApplyTextFieldValue(
                            applySsmlInsertion(textFieldValue) {
                                "<sub alias=\"$safeSpoken\">$safeWritten</sub>"
                            }
                        )
                    }
                    activeDialog = null
                },
                onDismiss = { activeDialog = null }
            )
        } else {
            val (titleRes, promptRes, tagBuilder) = when (mode) {
                SsmlPromptDialogMode.EMPHASIS -> Triple(
                    R.string.label_ssml_emphasis_add,
                    R.string.label_ssml_text_prompt_emphasis
                ) { txt: String -> "<emphasis level=\"strong\">$txt</emphasis>" }

                SsmlPromptDialogMode.SLOW -> Triple(
                    R.string.label_ssml_slow,
                    R.string.label_ssml_text_prompt_slow
                ) { txt: String -> "<prosody rate=\"slow\">$txt</prosody>" }

                SsmlPromptDialogMode.FAST -> Triple(
                    R.string.label_ssml_fast,
                    R.string.label_ssml_text_prompt_fast
                ) { txt: String -> "<prosody rate=\"fast\">$txt</prosody>" }

                SsmlPromptDialogMode.PITCH_HIGH -> Triple(
                    R.string.label_ssml_pitch_high,
                    R.string.label_ssml_text_prompt_pitch
                ) { txt: String -> "<prosody pitch=\"+15%\">$txt</prosody>" }

                SsmlPromptDialogMode.PITCH_LOW -> Triple(
                    R.string.label_ssml_pitch_low,
                    R.string.label_ssml_text_prompt_pitch
                ) { txt: String -> "<prosody pitch=\"-15%\">$txt</prosody>" }

                SsmlPromptDialogMode.SPELL -> Triple(
                    R.string.label_ssml_spell,
                    R.string.label_ssml_text_prompt_spell
                ) { txt: String -> "<say-as interpret-as=\"characters\">$txt</say-as>" }

                SsmlPromptDialogMode.ALIAS -> Triple(
                    R.string.label_ssml_alias,
                    R.string.label_ssml_alias_written
                ) { txt: String -> txt }
            }

            SsmlSingleTextInputDialog(
                title = stringResource(titleRes),
                hint = stringResource(promptRes),
                onConfirm = { input ->
                    val cleaned = input.trim()
                    if (cleaned.isNotEmpty()) {
                        onApplyTextFieldValue(
                            applySsmlInsertion(textFieldValue) { tagBuilder(cleaned) }
                        )
                    }
                    activeDialog = null
                },
                onDismiss = { activeDialog = null }
            )
        }
    }
}

@Composable
private fun SsmlActionChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .height(36.dp)
            .background(MaterialTheme.colorScheme.background)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun SsmlSingleTextInputDialog(
    title: String,
    hint: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    BasicTextField(
                        value = value,
                        onValueChange = { value = it },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onBackground
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (value.isEmpty()) {
                                Text(
                                    text = hint,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            inner()
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = stringResource(R.string.label_cancel),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = { onConfirm(value) },
                        enabled = value.isNotBlank()
                    ) {
                        Text(
                            text = stringResource(R.string.label_add),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SsmlAliasInputDialog(
    initialWritten: String,
    onConfirm: (written: String, spoken: String) -> Unit,
    onDismiss: () -> Unit
) {
    var written by remember(initialWritten) { mutableStateOf(initialWritten) }
    var spoken by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.label_ssml_alias),
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    BasicTextField(
                        value = written,
                        onValueChange = { written = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onBackground
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (written.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.label_ssml_alias_written),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            inner()
                        }
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    BasicTextField(
                        value = spoken,
                        onValueChange = { spoken = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onBackground
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (spoken.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.label_ssml_alias_spoken),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            inner()
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = stringResource(R.string.label_cancel),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = { onConfirm(written, spoken) },
                        enabled = written.isNotBlank() && spoken.isNotBlank()
                    ) {
                        Text(
                            text = stringResource(R.string.label_add),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
