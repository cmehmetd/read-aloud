package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.audio.SsmlParser
import com.example.model.ReadAloudUiState
import com.example.ui.components.DropdownBoxButton
import com.example.ui.components.ExportProgressBanner
import com.example.ui.components.PlayStopCornerButton
import com.example.ui.components.SsmlQuickActionBar
import com.example.ui.components.VoicePickerDialog
import com.example.video.MarkdownVideoParser
import com.example.video.SlideCanvasRenderer
import com.example.video.VideoResolution
import com.example.video.VideoStyleDefaults
import com.example.video.VideoTheme
import com.example.video.VideoTransitionType
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun VideoScreen(
    uiState: ReadAloudUiState,
    onTopicChange: (String) -> Unit,
    onCopyPromptClick: () -> Unit,
    onScriptChange: (String) -> Unit,
    onLoadSampleClick: () -> Unit,
    onPickScriptFileClick: () -> Unit,
    onUpdateVideoStyle: (VideoStyleDefaults) -> Unit,
    onSelectVoice: (String?) -> Unit,
    onPreviewVoice: (String) -> Unit,
    onStopPreview: () -> Unit,
    onPlayStopPreviewClick: () -> Unit,
    onExportVideoClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    var showVoiceDialog by remember { mutableStateOf(false) }
    var showStyleDialog by remember { mutableStateOf(false) }
    var showSlidePreview by remember { mutableStateOf(false) }
    var manualPreviewIndex by remember { mutableIntStateOf(0) }
    var textFieldValue by remember { mutableStateOf(TextFieldValue(uiState.videoMarkdownScript)) }
    LaunchedEffect(uiState.videoMarkdownScript) {
        if (textFieldValue.text != uiState.videoMarkdownScript) {
            textFieldValue = TextFieldValue(
                text = uiState.videoMarkdownScript,
                selection = TextRange(uiState.videoMarkdownScript.length)
            )
        }
    }

    val styleDefaults = remember(uiState.settings) {
        VideoStyleDefaults(
            resolution = VideoResolution.fromKey(uiState.settings.videoResolutionKey),
            transitionType = VideoTransitionType.fromKey(uiState.settings.videoTransitionKey),
            transitionDurationSec = uiState.settings.videoTransitionDurationSec,
            defaultFontSizeSp = uiState.settings.videoFontSizeSp,
            theme = VideoTheme.fromKey(uiState.settings.videoThemeId),
            showCounter = uiState.settings.videoShowCounter,
            showProgressBar = uiState.settings.videoShowProgressBar
        )
    }

    val parsedScript = remember(uiState.videoMarkdownScript, styleDefaults) {
        MarkdownVideoParser.parse(uiState.videoMarkdownScript, styleDefaults)
    }
    val hasSsml = remember(uiState.videoMarkdownScript) {
        SsmlParser.containsSsml(uiState.videoMarkdownScript)
    }

    val slideCount = parsedScript.slides.size
    LaunchedEffect(slideCount) {
        if (slideCount == 0) {
            manualPreviewIndex = 0
        } else if (manualPreviewIndex >= slideCount) {
            manualPreviewIndex = slideCount - 1
        }
    }

    LaunchedEffect(uiState.activeVideoSlideIndex) {
        val activeIdx = uiState.activeVideoSlideIndex
        if (activeIdx != null && activeIdx in 0 until slideCount) {
            manualPreviewIndex = activeIdx
        }
    }

    val previewBitmap = remember(parsedScript, manualPreviewIndex, showSlidePreview) {
        if (!showSlidePreview || parsedScript.slides.isEmpty()) {
            null
        } else {
            val idx = manualPreviewIndex.coerceIn(0, parsedScript.slides.lastIndex)
            val previewW = 640
            val previewH = if (parsedScript.resolution.height > parsedScript.resolution.width) 960 else 360
            Bitmap.createBitmap(previewW, previewH, Bitmap.Config.ARGB_8888).also { bmp ->
                SlideCanvasRenderer.renderSlideToBitmap(
                    script = parsedScript,
                    slide = parsedScript.slides[idx],
                    bitmap = bmp
                )
            }
        }
    }

    val selectedVoiceDisplay = uiState.availableVoices
        .firstOrNull { it.name == uiState.settings.selectedVoiceName }
        ?.name
        ?: stringResource(R.string.select_voice)

    val activeTheme = remember(parsedScript.themeName) {
        VideoTheme.fromKey(parsedScript.themeName)
    }
    val activeStyleSummary = remember(activeTheme, parsedScript) {
        val transitionText = if (parsedScript.transitionType == VideoTransitionType.NONE) {
            parsedScript.transitionType.label
        } else {
            "${parsedScript.transitionType.label} (${String.format(Locale.US, "%.1f", parsedScript.transitionDurationSec)} sn)"
        }
        "${activeTheme.label} • $transitionText • ${parsedScript.resolution.label} • ${parsedScript.defaultFontSizeSp.toInt()} sp"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Top bar: voice dropdown + Export MP4 icon button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DropdownBoxButton(
                label = selectedVoiceDisplay,
                onClick = { showVoiceDialog = true },
                modifier = Modifier
                    .weight(1f)
                    .testTag("video_voice_selector_button")
            )

            IconButton(
                onClick = onExportVideoClick,
                enabled = !uiState.exportProgress.isExporting,
                modifier = Modifier
                    .size(48.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .testTag("export_video_button")
            ) {
                if (uiState.exportProgress.isExporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.5.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Movie,
                        contentDescription = stringResource(R.string.cd_save_video),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        ExportProgressBanner(exportProgress = uiState.exportProgress)

        // AI Prompt row: topic + Get Prompt
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                BasicTextField(
                    value = uiState.videoTopic,
                    onValueChange = onTopicChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 16.sp
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("video_topic_input"),
                    decorationBox = { innerTextField ->
                        if (uiState.videoTopic.isEmpty()) {
                            Text(
                                text = stringResource(R.string.enter_topic_hint),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 16.sp
                                )
                            )
                        }
                        innerTextField()
                    }
                )
            }

            Box(
                modifier = Modifier
                    .width(126.dp)
                    .height(48.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(onClick = onCopyPromptClick)
                    .testTag("video_get_prompt_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.get_prompt),
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                )
            }
        }

        // Studio Action Strip: Sample, Load .md/.txt, Customize Appearance, Slide Preview
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 6.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VideoChipAction(
                icon = Icons.Outlined.AutoAwesome,
                label = stringResource(R.string.label_video_sample),
                selected = false,
                onClick = onLoadSampleClick,
                testTag = "video_load_sample_button"
            )
            VideoChipAction(
                icon = Icons.Outlined.FileOpen,
                label = stringResource(R.string.label_video_load_file),
                selected = false,
                onClick = onPickScriptFileClick,
                testTag = "video_load_file_button"
            )
            VideoChipAction(
                icon = Icons.Outlined.Palette,
                label = stringResource(R.string.label_video_customize),
                selected = showStyleDialog,
                onClick = { showStyleDialog = true },
                testTag = "video_customize_style_button"
            )
            VideoChipAction(
                icon = Icons.Outlined.Slideshow,
                label = if (slideCount > 0) {
                    stringResource(R.string.label_video_scene_count, slideCount)
                } else {
                    stringResource(R.string.label_video_preview_slides)
                },
                selected = showSlidePreview,
                onClick = { showSlidePreview = !showSlidePreview },
                testTag = "video_toggle_preview_button"
            )
        }

        // Active Theme / Transition / Resolution Quick Summary Strip (tappable to customize)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable { showStyleDialog = true }
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("video_active_style_strip"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(Color(AndroidColor.parseColor(activeTheme.previewBgColorHex)))
                    .border(
                        width = 2.dp,
                        color = Color(AndroidColor.parseColor(activeTheme.previewAccentColorHex)),
                        shape = CircleShape
                    )
            )
            Text(
                text = activeStyleSummary,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = stringResource(R.string.label_video_customize),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }

        // Live Visual Slide Preview Card (optional toggle)
        if (showSlidePreview && previewBitmap != null && slideCount > 0) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val aspect = if (parsedScript.resolution.height > parsedScript.resolution.width) {
                    1.15f
                } else {
                    16f / 9f
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(175.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.label_video_preview_slides),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .aspectRatio(aspect, matchHeightConstraintsFirst = true)
                            .fillMaxSize()
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            manualPreviewIndex = (manualPreviewIndex - 1).coerceAtLeast(0)
                        },
                        enabled = manualPreviewIndex > 0,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Text(
                        text = "${manualPreviewIndex + 1} / $slideCount • ${parsedScript.resolution.label}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(
                        onClick = {
                            manualPreviewIndex = (manualPreviewIndex + 1).coerceAtMost(slideCount - 1)
                        },
                        enabled = manualPreviewIndex < slideCount - 1,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        }

        // Main Markdown + SSML Script Editor
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp)
                .padding(bottom = 14.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            val scrollState = rememberScrollState()
            BasicTextField(
                value = textFieldValue,
                onValueChange = { updated ->
                    textFieldValue = updated
                    if (updated.text != uiState.videoMarkdownScript) {
                        onScriptChange(updated.text)
                    }
                },
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 15.sp,
                    lineHeight = 22.sp
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 58.dp)
                    .verticalScroll(scrollState)
                    .testTag("video_script_input"),
                decorationBox = { innerTextField ->
                    if (textFieldValue.text.isEmpty()) {
                        Text(
                            text = stringResource(R.string.label_video_hint),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 15.sp,
                                lineHeight = 22.sp
                            )
                        )
                    }
                    innerTextField()
                }
            )

            if (hasSsml) {
                Text(
                    text = stringResource(R.string.label_ssml_active),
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
                    tagPrefix = "video",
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
                        .testTag("video_paste_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentPaste,
                        contentDescription = stringResource(R.string.cd_paste_clipboard),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(2.dp))
                PlayStopCornerButton(
                    isPlaying = uiState.isPlaying,
                    onClick = onPlayStopPreviewClick,
                    testTag = "play_video_preview_button"
                )
            }
        }
    }

    if (showVoiceDialog) {
        VoicePickerDialog(
            title = stringResource(R.string.label_select_voice_title),
            voices = uiState.availableVoices,
            selectedVoiceName = uiState.settings.selectedVoiceName,
            previewingVoiceName = uiState.previewingVoiceName,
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

    if (showStyleDialog) {
        VideoStyleCustomizationDialog(
            initialStyle = VideoStyleDefaults(
                resolution = parsedScript.resolution,
                transitionType = parsedScript.transitionType,
                transitionDurationSec = parsedScript.transitionDurationSec,
                defaultFontSizeSp = parsedScript.defaultFontSizeSp,
                theme = VideoTheme.fromKey(parsedScript.themeName),
                showCounter = parsedScript.showCounter,
                showProgressBar = parsedScript.showProgressBar
            ),
            onApply = { updatedStyle ->
                onUpdateVideoStyle(updatedStyle)
                showStyleDialog = false
            },
            onDismiss = { showStyleDialog = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VideoStyleCustomizationDialog(
    initialStyle: VideoStyleDefaults,
    onApply: (VideoStyleDefaults) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTheme by remember(initialStyle) { mutableStateOf(initialStyle.theme) }
    var selectedTransition by remember(initialStyle) { mutableStateOf(initialStyle.transitionType) }
    var transitionDuration by remember(initialStyle) { mutableFloatStateOf(initialStyle.transitionDurationSec) }
    var selectedResolution by remember(initialStyle) { mutableStateOf(initialStyle.resolution) }
    var fontSizeSp by remember(initialStyle) { mutableFloatStateOf(initialStyle.defaultFontSizeSp) }
    var showCounter by remember(initialStyle) { mutableStateOf(initialStyle.showCounter) }
    var showProgressBar by remember(initialStyle) { mutableStateOf(initialStyle.showProgressBar) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("video_style_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(R.string.label_video_style_title),
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                // 1. Video Theme Picker
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.label_video_theme),
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VideoTheme.entries.forEach { theme ->
                            val isSelected = theme == selectedTheme
                            Surface(
                                color = MaterialTheme.colorScheme.background,
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable { selectedTheme = theme }
                                    .testTag("video_theme_${theme.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(Color(AndroidColor.parseColor(theme.previewBgColorHex)))
                                            .border(
                                                width = 2.dp,
                                                color = Color(AndroidColor.parseColor(theme.previewAccentColorHex)),
                                                shape = CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = Color(AndroidColor.parseColor(theme.previewAccentColorHex)),
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = theme.label,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Transition Effect
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.label_video_transition),
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VideoTransitionType.entries.forEach { transition ->
                            StyleOptionChip(
                                label = transition.label,
                                selected = transition == selectedTransition,
                                onClick = { selectedTransition = transition },
                                testTag = "video_transition_${transition.key}"
                            )
                        }
                    }
                }

                // 3. Transition Duration (visible when transition != NONE)
                if (selectedTransition != VideoTransitionType.NONE) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.label_video_transition_duration),
                            color = MaterialTheme.colorScheme.onBackground,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0.2f, 0.4f, 0.7f, 1.0f).forEach { sec ->
                                val isSelected = kotlin.math.abs(transitionDuration - sec) < 0.08f
                                StyleOptionChip(
                                    label = "${String.format(Locale.US, "%.1f", sec)} sn",
                                    selected = isSelected,
                                    onClick = { transitionDuration = sec },
                                    testTag = "video_duration_${(sec * 10).roundToInt()}"
                                )
                            }
                        }
                    }
                }

                // 4. Resolution Picker
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.label_video_resolution),
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VideoResolution.entries.forEach { res ->
                            StyleOptionChip(
                                label = res.label,
                                selected = res == selectedResolution,
                                onClick = { selectedResolution = res },
                                testTag = "video_res_${res.key}"
                            )
                        }
                    }
                }

                // 5. Font Size Slider
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.label_video_font_size),
                            color = MaterialTheme.colorScheme.onBackground,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${fontSizeSp.roundToInt()} sp",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = fontSizeSp,
                        onValueChange = { fontSizeSp = it },
                        valueRange = 20f..48f,
                        steps = 13,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("video_font_size_slider")
                    )
                }

                // 6. Slide Overlays (Counter & Progress Bar)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.label_video_slide_elements),
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showCounter = !showCounter }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.label_video_show_counter),
                            color = MaterialTheme.colorScheme.onBackground,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = showCounter,
                            onCheckedChange = { showCounter = it },
                            modifier = Modifier.testTag("video_show_counter_switch")
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showProgressBar = !showProgressBar }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.label_video_show_progress),
                            color = MaterialTheme.colorScheme.onBackground,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = showProgressBar,
                            onCheckedChange = { showProgressBar = it },
                            modifier = Modifier.testTag("video_show_progress_switch")
                        )
                    }
                }

                // Dialog Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = stringResource(R.string.label_cancel),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onApply(
                                VideoStyleDefaults(
                                    resolution = selectedResolution,
                                    transitionType = selectedTransition,
                                    transitionDurationSec = transitionDuration,
                                    defaultFontSizeSp = fontSizeSp.roundToInt().toFloat(),
                                    theme = selectedTheme,
                                    showCounter = showCounter,
                                    showProgressBar = showProgressBar
                                )
                            )
                        },
                        modifier = Modifier.testTag("video_style_apply_button")
                    ) {
                        Text(text = stringResource(R.string.label_save))
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun VideoChipAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

