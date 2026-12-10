package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ReadAloudUiState
import com.example.ui.components.DropdownBoxButton
import com.example.ui.components.ExportProgressBanner
import com.example.ui.components.PlayStopCornerButton
import com.example.ui.components.SaveAudioButton
import com.example.ui.components.SsmlQuickActionBar
import com.example.ui.components.VoicePickerDialog

@Composable
fun PodcastScreen(
    uiState: ReadAloudUiState,
    onTopicChange: (String) -> Unit,
    onScriptChange: (String) -> Unit,
    onSelectHostVoice: (String?) -> Unit,
    onSelectGuestVoice: (String?) -> Unit,
    onPreviewVoice: (String) -> Unit,
    onStopPreview: () -> Unit,
    onCopyPromptClick: () -> Unit,
    onPlayStopClick: () -> Unit,
    onSaveClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showHostDialog by remember { mutableStateOf(false) }
    var showGuestDialog by remember { mutableStateOf(false) }
    val clipboardManager = LocalClipboardManager.current
    var textFieldValue by remember { mutableStateOf(TextFieldValue(uiState.podcastScript)) }
    LaunchedEffect(uiState.podcastScript) {
        if (textFieldValue.text != uiState.podcastScript) {
            textFieldValue = TextFieldValue(
                text = uiState.podcastScript,
                selection = TextRange(uiState.podcastScript.length)
            )
        }
    }

    val hostLabel = uiState.availableVoices
        .firstOrNull { it.name == uiState.settings.hostVoiceName }
        ?.name
        ?: stringResource(R.string.host)

    val guestLabel = uiState.availableVoices
        .firstOrNull { it.name == uiState.settings.guestVoiceName }
        ?.name
        ?: stringResource(R.string.guest)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.podcast_mode),
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp
                )
            )
            SaveAudioButton(
                isExporting = uiState.exportProgress.isExporting,
                onClick = onSaveClick
            )
        }

        ExportProgressBanner(exportProgress = uiState.exportProgress)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                BasicTextField(
                    value = uiState.podcastTopic,
                    onValueChange = onTopicChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 17.sp
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("podcast_topic_input"),
                    decorationBox = { innerTextField ->
                        if (uiState.podcastTopic.isEmpty()) {
                            Text(
                                text = stringResource(R.string.enter_topic_hint),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                            )
                        }
                        innerTextField()
                    }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(0.46f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DropdownBoxButton(
                        label = hostLabel,
                        onClick = { showHostDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("podcast_host_voice_button")
                    )
                    DropdownBoxButton(
                        label = guestLabel,
                        onClick = { showGuestDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("podcast_guest_voice_button")
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(0.54f)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(onClick = onCopyPromptClick)
                        .testTag("podcast_get_prompt_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.get_prompt),
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = 20.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                val scrollState = rememberScrollState()
                BasicTextField(
                    value = textFieldValue,
                    onValueChange = { updated ->
                        textFieldValue = updated
                        if (updated.text != uiState.podcastScript) {
                            onScriptChange(updated.text)
                        }
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 16.sp
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 58.dp)
                        .verticalScroll(scrollState)
                        .testTag("podcast_script_input"),
                    decorationBox = { innerTextField ->
                        if (textFieldValue.text.isEmpty()) {
                            Text(
                                text = stringResource(R.string.paste_response_hint),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                            )
                        }
                        innerTextField()
                    }
                )

                uiState.activeSpeakerLabel?.let { speaker ->
                    Text(
                        text = speaker,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 10.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SsmlQuickActionBar(
                        textFieldValue = textFieldValue,
                        onApplyTextFieldValue = { updated ->
                            textFieldValue = updated
                            onScriptChange(updated.text)
                        },
                        tagPrefix = "podcast",
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(
                        onClick = {
                            val pasted = clipboardManager.getText()?.text
                            if (!pasted.isNullOrBlank()) {
                                textFieldValue = TextFieldValue(pasted, TextRange(pasted.length))
                                onScriptChange(pasted)
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("podcast_paste_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentPaste,
                            contentDescription = stringResource(R.string.cd_paste_clipboard),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    PlayStopCornerButton(
                        isPlaying = uiState.isPlaying,
                        onClick = onPlayStopClick,
                        testTag = "play_podcast_button"
                    )
                }
            }
        }
    }

    if (showHostDialog) {
        VoicePickerDialog(
            title = stringResource(R.string.label_select_host_voice),
            voices = uiState.availableVoices,
            selectedVoiceName = uiState.settings.hostVoiceName,
            previewingVoiceName = uiState.previewingVoiceName,
            onPreviewVoice = onPreviewVoice,
            onSelect = {
                onStopPreview()
                onSelectHostVoice(it)
                showHostDialog = false
            },
            onDismiss = {
                onStopPreview()
                showHostDialog = false
            }
        )
    }

    if (showGuestDialog) {
        VoicePickerDialog(
            title = stringResource(R.string.label_select_guest_voice),
            voices = uiState.availableVoices,
            selectedVoiceName = uiState.settings.guestVoiceName,
            previewingVoiceName = uiState.previewingVoiceName,
            onPreviewVoice = onPreviewVoice,
            onSelect = {
                onStopPreview()
                onSelectGuestVoice(it)
                showGuestDialog = false
            },
            onDismiss = {
                onStopPreview()
                showGuestDialog = false
            }
        )
    }
}
