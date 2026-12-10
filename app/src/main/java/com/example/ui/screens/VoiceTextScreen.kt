package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ReadAloudUiState
import com.example.ui.components.ExportProgressBanner
import com.example.ui.components.PlayStopCornerButton
import com.example.ui.components.ProsodySlidersSection
import com.example.ui.components.VoiceTopBar

@Composable
fun VoiceTextScreen(
    uiState: ReadAloudUiState,
    onTextChange: (String) -> Unit,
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
                .padding(horizontal = 16.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            val scrollState = rememberScrollState()
            BasicTextField(
                value = uiState.inputText,
                onValueChange = onTextChange,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 17.sp
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 52.dp)
                    .verticalScroll(scrollState)
                    .testTag("text_input_field"),
                decorationBox = { innerTextField ->
                    if (uiState.inputText.isEmpty()) {
                        Text(
                            text = stringResource(R.string.enter_text_hint),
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

            PlayStopCornerButton(
                isPlaying = uiState.isPlaying,
                onClick = onPlayStopClick,
                testTag = "play_text_button",
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
            )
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
