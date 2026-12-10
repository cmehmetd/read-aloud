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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ReadAloudUiState
import com.example.ui.components.ExportProgressBanner
import com.example.ui.components.PlayStopCornerButton
import com.example.ui.components.ProsodySlidersSection
import com.example.ui.components.VoiceTopBar

@Composable
fun DocumentScreen(
    uiState: ReadAloudUiState,
    onPickFileClick: () -> Unit,
    onClearFileClick: () -> Unit,
    onSelectVoice: (String?) -> Unit,
    onPreviewVoice: (String) -> Unit,
    onStopPreview: () -> Unit,
    onPlayStopClick: () -> Unit,
    onSaveClick: () -> Unit,
    onRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        VoiceTopBar(
            selectedVoiceName = uiState.settings.selectedVoiceName,
            availableVoices = uiState.availableVoices,
            previewingVoiceName = uiState.previewingVoiceName,
            isExporting = uiState.exportProgress.isExporting,
            onSelectVoice = onSelectVoice,
            onPreviewVoice = onPreviewVoice,
            onStopPreview = onStopPreview,
            onSaveClick = onSaveClick
        )

        ExportProgressBanner(exportProgress = uiState.exportProgress)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            when {
                uiState.isParsingFile -> {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                uiState.selectedFileName == null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(240.dp)
                                .height(54.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable(onClick = onPickFileClick)
                                .testTag("choose_file_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.choose_file),
                                color = MaterialTheme.colorScheme.onBackground,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.supported_files_note),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                else -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(start = 14.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = uiState.selectedFileName,
                                color = MaterialTheme.colorScheme.onBackground,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onPickFileClick,
                                modifier = Modifier.testTag("change_file_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.label_change_file),
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            IconButton(
                                onClick = onClearFileClick,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("clear_file_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.cd_clear_file),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            val scrollState = rememberScrollState()
                            Text(
                                text = uiState.extractedFileText,
                                color = MaterialTheme.colorScheme.onBackground,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 52.dp)
                                    .verticalScroll(scrollState)
                                    .testTag("document_preview_text")
                            )

                            PlayStopCornerButton(
                                isPlaying = uiState.isPlaying,
                                onClick = onPlayStopClick,
                                testTag = "play_document_button",
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp)
                            )
                        }
                    }
                }
            }
        }

        ProsodySlidersSection(
            speechRate = uiState.settings.speechRate,
            speechPitch = uiState.settings.speechPitch,
            onRateChange = onRateChange,
            onPitchChange = onPitchChange,
            modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
        )
    }
}
