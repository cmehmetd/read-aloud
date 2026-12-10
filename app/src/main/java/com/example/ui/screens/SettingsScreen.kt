package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.audio.PromptTemplates
import com.example.model.AppSettings
import com.example.model.AudioFormat
import com.example.model.ThemeMode

private enum class EditingPromptType {
    TEXT,
    PODCAST,
    VIDEO
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onPickSaveLocation: () -> Unit,
    onTogglePodcastMode: (Boolean) -> Unit,
    onSelectAudioFormat: (AudioFormat) -> Unit,
    onSaveCustomTextPrompt: (String?) -> Unit,
    onSaveCustomPodcastPrompt: (String?) -> Unit,
    onSaveCustomVideoPrompt: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var themeMenuExpanded by remember { mutableStateOf(false) }
    var formatMenuExpanded by remember { mutableStateOf(false) }
    var editingPromptType by remember { mutableStateOf<EditingPromptType?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Uygulama Renkleri
        SettingsRowContainer(
            onClick = { themeMenuExpanded = true },
            modifier = Modifier.testTag("settings_theme_row")
        ) {
            Text(
                text = stringResource(R.string.app_colors),
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp),
                modifier = Modifier.weight(1f)
            )
            Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = settings.themeMode.label,
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(26.dp)
                    )
                }

                DropdownMenu(
                    expanded = themeMenuExpanded,
                    onDismissRequest = { themeMenuExpanded = false },
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = mode.label,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            },
                            onClick = {
                                onSelectThemeMode(mode)
                                themeMenuExpanded = false
                            }
                        )
                    }
                }
            }
        }

        // 2. Kaydetme Konumu
        SettingsRowContainer(
            onClick = onPickSaveLocation,
            modifier = Modifier.testTag("settings_save_location_row")
        ) {
            Text(
                text = stringResource(R.string.save_location),
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = settings.saveFolderDisplayName,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }

        // 3. Podcast Modu
        SettingsRowContainer(
            onClick = { onTogglePodcastMode(!settings.isPodcastModeEnabled) },
            modifier = Modifier.testTag("settings_podcast_mode_row")
        ) {
            Text(
                text = stringResource(R.string.podcast_mode),
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp),
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = settings.isPodcastModeEnabled,
                onCheckedChange = onTogglePodcastMode,
                modifier = Modifier.testTag("settings_podcast_mode_switch"),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.primary,
                    checkedTrackColor = MaterialTheme.colorScheme.tertiary,
                    checkedBorderColor = Color.Transparent,
                    uncheckedThumbColor = MaterialTheme.colorScheme.primary,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }

        // 4. Ses formatı
        SettingsRowContainer(
            onClick = { formatMenuExpanded = true },
            modifier = Modifier.testTag("settings_audio_format_row")
        ) {
            Text(
                text = stringResource(R.string.audio_format),
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp),
                modifier = Modifier.weight(1f)
            )
            Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = settings.audioFormat.label,
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(26.dp)
                    )
                }

                DropdownMenu(
                    expanded = formatMenuExpanded,
                    onDismissRequest = { formatMenuExpanded = false },
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    AudioFormat.entries.forEach { format ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = format.label,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            },
                            onClick = {
                                onSelectAudioFormat(format)
                                formatMenuExpanded = false
                            }
                        )
                    }
                }
            }
        }

        // 5. Metin Seslendirme Promptu
        PromptSettingsRow(
            title = stringResource(R.string.label_text_prompt_title),
            isCustomized = !settings.customTextPrompt.isNullOrBlank(),
            onClick = { editingPromptType = EditingPromptType.TEXT },
            testTag = "settings_text_prompt_row"
        )

        // 6. Podcast Promptu
        PromptSettingsRow(
            title = stringResource(R.string.label_podcast_prompt_title),
            isCustomized = !settings.customPodcastPrompt.isNullOrBlank(),
            onClick = { editingPromptType = EditingPromptType.PODCAST },
            testTag = "settings_podcast_prompt_row"
        )

        // 7. Video Promptu
        PromptSettingsRow(
            title = stringResource(R.string.label_video_prompt_title),
            isCustomized = !settings.customVideoPrompt.isNullOrBlank(),
            onClick = { editingPromptType = EditingPromptType.VIDEO },
            testTag = "settings_video_prompt_row"
        )
    }

    when (editingPromptType) {
        EditingPromptType.TEXT -> {
            PromptEditorDialog(
                title = stringResource(R.string.label_text_prompt_title),
                initialText = settings.customTextPrompt?.takeIf { it.isNotBlank() }
                    ?: PromptTemplates.DEFAULT_TEXT_PROMPT,
                defaultText = PromptTemplates.DEFAULT_TEXT_PROMPT,
                onSave = { updated ->
                    val trimmed = updated.trim()
                    if (trimmed == PromptTemplates.DEFAULT_TEXT_PROMPT.trim() || trimmed.isEmpty()) {
                        onSaveCustomTextPrompt(null)
                    } else {
                        onSaveCustomTextPrompt(trimmed)
                    }
                    editingPromptType = null
                },
                onResetToDefault = {
                    onSaveCustomTextPrompt(null)
                    editingPromptType = null
                },
                onDismiss = { editingPromptType = null }
            )
        }

        EditingPromptType.PODCAST -> {
            PromptEditorDialog(
                title = stringResource(R.string.label_podcast_prompt_title),
                initialText = settings.customPodcastPrompt?.takeIf { it.isNotBlank() }
                    ?: PromptTemplates.DEFAULT_PODCAST_PROMPT,
                defaultText = PromptTemplates.DEFAULT_PODCAST_PROMPT,
                onSave = { updated ->
                    val trimmed = updated.trim()
                    if (trimmed == PromptTemplates.DEFAULT_PODCAST_PROMPT.trim() || trimmed.isEmpty()) {
                        onSaveCustomPodcastPrompt(null)
                    } else {
                        onSaveCustomPodcastPrompt(trimmed)
                    }
                    editingPromptType = null
                },
                onResetToDefault = {
                    onSaveCustomPodcastPrompt(null)
                    editingPromptType = null
                },
                onDismiss = { editingPromptType = null }
            )
        }

        EditingPromptType.VIDEO -> {
            PromptEditorDialog(
                title = stringResource(R.string.label_video_prompt_title),
                initialText = settings.customVideoPrompt?.takeIf { it.isNotBlank() }
                    ?: PromptTemplates.DEFAULT_VIDEO_PROMPT,
                defaultText = PromptTemplates.DEFAULT_VIDEO_PROMPT,
                onSave = { updated ->
                    val trimmed = updated.trim()
                    if (trimmed == PromptTemplates.DEFAULT_VIDEO_PROMPT.trim() || trimmed.isEmpty()) {
                        onSaveCustomVideoPrompt(null)
                    } else {
                        onSaveCustomVideoPrompt(trimmed)
                    }
                    editingPromptType = null
                },
                onResetToDefault = {
                    onSaveCustomVideoPrompt(null)
                    editingPromptType = null
                },
                onDismiss = { editingPromptType = null }
            )
        }

        null -> Unit
    }
}

@Composable
private fun PromptSettingsRow(
    title: String,
    isCustomized: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    SettingsRowContainer(
        onClick = onClick,
        modifier = Modifier.testTag(testTag)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(
                    if (isCustomized) R.string.label_prompt_custom else R.string.label_prompt_default
                ),
                color = if (isCustomized) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.Outlined.Edit,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun PromptEditorDialog(
    title: String,
    initialText: String,
    defaultText: String,
    onSave: (String) -> Unit,
    onResetToDefault: () -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(initialText) { mutableStateOf(initialText) }
    val scrollState = rememberScrollState()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.label_prompt_placeholder_hint),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .background(MaterialTheme.colorScheme.background)
                        .padding(12.dp)
                ) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .testTag("prompt_editor_input")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            draft = defaultText
                            onResetToDefault()
                        },
                        modifier = Modifier.testTag("prompt_reset_default_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.RestartAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.label_reset_default_prompt),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onDismiss) {
                            Text(
                                text = stringResource(R.string.label_cancel),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = { onSave(draft) },
                            modifier = Modifier.testTag("prompt_save_button")
                        ) {
                            Text(
                                text = stringResource(R.string.label_save),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsRowContainer(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}
