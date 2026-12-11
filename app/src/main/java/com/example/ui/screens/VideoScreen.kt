package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.audio.SsmlParser
import com.example.model.ReadAloudUiState
import com.example.ui.components.DropdownBoxButton
import com.example.ui.components.ExportProgressBanner
import com.example.ui.components.PlayStopCornerButton
import com.example.ui.components.SsmlQuickActionBar
import com.example.ui.components.VoicePickerDialog
import com.example.video.HtmlSceneTiming
import com.example.video.HtmlVideoParser
import com.example.video.VideoResolution
import com.example.video.VideoStyleDefaults
import com.example.video.VideoTheme
import com.example.video.VideoTransitionType
import java.io.ByteArrayInputStream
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
            showProgressBar = uiState.settings.videoShowProgressBar,
            sceneCount = uiState.settings.videoSceneCount
        )
    }

    val parsedScript = remember(uiState.videoMarkdownScript, styleDefaults) {
        HtmlVideoParser.parse(uiState.videoMarkdownScript, styleDefaults)
    }
    val hasSsml = remember(uiState.videoMarkdownScript) {
        SsmlParser.containsSsml(uiState.videoMarkdownScript)
    }

    val sceneCount = parsedScript.scenes.size
    LaunchedEffect(sceneCount) {
        if (sceneCount == 0) {
            manualPreviewIndex = 0
        } else if (manualPreviewIndex >= sceneCount) {
            manualPreviewIndex = sceneCount - 1
        }
    }

    LaunchedEffect(uiState.activeVideoSlideIndex) {
        val activeIdx = uiState.activeVideoSlideIndex
        if (activeIdx != null && activeIdx in 0 until sceneCount) {
            manualPreviewIndex = activeIdx
        }
    }

    val rawPreviewHtml = remember(parsedScript, showSlidePreview) {
        if (!showSlidePreview || parsedScript.scenes.isEmpty()) {
            null
        } else {
            val isPortrait = parsedScript.resolution.height > parsedScript.resolution.width
            val previewW = if (isPortrait) 360 else 640
            val previewH = if (isPortrait) 640 else 360
            val dummyTimings = parsedScript.scenes.mapIndexed { idx, _ ->
                HtmlSceneTiming(sceneIndex = idx, startMs = idx * 3500L, endMs = (idx + 1) * 3500L)
            }
            HtmlVideoParser.buildRuntimeHtml(
                script = parsedScript,
                sceneTimings = dummyTimings,
                width = previewW,
                height = previewH,
                exportMode = false,
                initialSceneIndex = manualPreviewIndex.coerceIn(0, parsedScript.scenes.lastIndex)
            )
        }
    }

    var previewHtml by remember { mutableStateOf(rawPreviewHtml) }
    LaunchedEffect(rawPreviewHtml) {
        if (rawPreviewHtml == null || previewHtml == null) {
            previewHtml = rawPreviewHtml
        } else {
            kotlinx.coroutines.delay(400L)
            previewHtml = rawPreviewHtml
        }
    }

    val selectedVoiceDisplay = uiState.availableVoices
        .firstOrNull { it.name == uiState.settings.selectedVoiceName }
        ?.name
        ?: stringResource(R.string.select_voice)

    val activeTheme = remember(parsedScript.themeName) {
        VideoTheme.fromKey(parsedScript.themeName)
    }
    val sceneAutoLabel = stringResource(R.string.label_video_scene_auto)
    val scenePrefLabel = if (uiState.settings.videoSceneCount <= 0) {
        "$sceneAutoLabel Sahne"
    } else {
        stringResource(R.string.label_video_scene_count, uiState.settings.videoSceneCount)
    }
    val activeStyleSummary = remember(activeTheme, parsedScript, scenePrefLabel) {
        val transitionText = if (parsedScript.transitionType == VideoTransitionType.NONE) {
            parsedScript.transitionType.label
        } else {
            "${parsedScript.transitionType.label} (${String.format(Locale.US, "%.1f", parsedScript.transitionDurationSec)} sn)"
        }
        "${activeTheme.label} • $transitionText • ${parsedScript.resolution.label} • ${parsedScript.defaultFontSizeSp.toInt()} sp • $scenePrefLabel"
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
                label = if (sceneCount > 0) {
                    stringResource(R.string.label_video_scene_count, sceneCount)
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

        // Live Interactive Animated HTML/CSS/JS Preview Card (optional toggle)
        val activePreviewHtml = previewHtml
        if (showSlidePreview && activePreviewHtml != null && sceneCount > 0) {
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
                    9f / 16f
                } else {
                    16f / 9f
                }
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.Center
                ) {
                    if (!uiState.exportProgress.isExporting) {
                        val widthIfMaxHeight = maxHeight * aspect
                        val (previewBoxW, previewBoxH) = if (widthIfMaxHeight <= maxWidth) {
                            widthIfMaxHeight to maxHeight
                        } else {
                            maxWidth to (maxWidth / aspect)
                        }
                        HtmlAnimatedWebViewPreview(
                            runtimeHtml = activePreviewHtml,
                            activeSceneIndex = manualPreviewIndex.coerceIn(0, sceneCount - 1),
                            modifier = Modifier.size(width = previewBoxW, height = previewBoxH)
                        )
                    } else {
                        Text(
                            text = uiState.exportProgress.statusText.ifBlank {
                                stringResource(R.string.label_exporting)
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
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
                        text = "${manualPreviewIndex + 1} / $sceneCount • ${parsedScript.resolution.label}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(
                        onClick = {
                            manualPreviewIndex = (manualPreviewIndex + 1).coerceAtMost(sceneCount - 1)
                        },
                        enabled = manualPreviewIndex < sceneCount - 1,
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
                showProgressBar = parsedScript.showProgressBar,
                sceneCount = uiState.settings.videoSceneCount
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
    var selectedSceneCount by remember(initialStyle) { mutableIntStateOf(initialStyle.sceneCount) }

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

                // 5. Target Scene Count (for AI Video Prompt)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.label_video_target_scenes),
                            color = MaterialTheme.colorScheme.onBackground,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (selectedSceneCount <= 0) {
                                stringResource(R.string.label_video_scene_auto)
                            } else {
                                stringResource(R.string.label_video_scene_count, selectedSceneCount)
                            },
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StyleOptionChip(
                            label = stringResource(R.string.label_video_scene_auto),
                            selected = selectedSceneCount <= 0,
                            onClick = { selectedSceneCount = 0 },
                            testTag = "video_scene_count_auto"
                        )
                        listOf(3, 5, 8, 10, 12).forEach { count ->
                            StyleOptionChip(
                                label = "$count",
                                selected = selectedSceneCount == count,
                                onClick = { selectedSceneCount = count },
                                testTag = "video_scene_count_$count"
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StyleOptionChip(
                            label = "−",
                            selected = false,
                            onClick = {
                                selectedSceneCount = when {
                                    selectedSceneCount <= 2 -> 0
                                    else -> selectedSceneCount - 1
                                }
                            },
                            testTag = "video_scene_count_minus"
                        )
                        Text(
                            text = if (selectedSceneCount <= 0) {
                                stringResource(R.string.label_video_scene_auto)
                            } else {
                                "$selectedSceneCount"
                            },
                            color = MaterialTheme.colorScheme.onBackground,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        StyleOptionChip(
                            label = "+",
                            selected = false,
                            onClick = {
                                selectedSceneCount = if (selectedSceneCount <= 0) {
                                    4
                                } else {
                                    (selectedSceneCount + 1).coerceAtMost(20)
                                }
                            },
                            testTag = "video_scene_count_plus"
                        )
                    }
                }

                // 6. Font Size Slider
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

                // 7. Slide Overlays (Counter & Progress Bar)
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
                                    showProgressBar = showProgressBar,
                                    sceneCount = selectedSceneCount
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

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HtmlAnimatedWebViewPreview(
    runtimeHtml: String,
    activeSceneIndex: Int,
    modifier: Modifier = Modifier
) {
    var recoveryKey by remember { mutableIntStateOf(0) }
    val safeHtml = previewHtmlForSafeLoad(runtimeHtml)

    key(recoveryKey) {
        val webViewHolder = remember { arrayOfNulls<WebView>(1) }
        val loadedHtmlRef = remember { arrayOfNulls<String>(1) }
        val crashRecoveryScheduled = remember { booleanArrayOf(false) }

        DisposableEffect(Unit) {
            onDispose {
                webViewHolder[0]?.let { wv ->
                    destroyPreviewWebViewSafely(wv)
                }
                webViewHolder[0] = null
            }
        }

        AndroidView(
            modifier = modifier.testTag("video_html_preview_webview"),
            factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(AndroidColor.BLACK)
                    setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                    }
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = false
                        databaseEnabled = false
                        allowFileAccess = false
                        allowContentAccess = false
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        textZoom = 100
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        setNeedInitialFocus(false)
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val url = request?.url?.toString().orEmpty()
                            val allowed = url.startsWith("about:") ||
                                url.startsWith("data:") ||
                                url.startsWith("blob:")
                            return if (allowed) {
                                null
                            } else {
                                WebResourceResponse(
                                    "text/plain",
                                    "utf-8",
                                    204,
                                    "No Content",
                                    emptyMap(),
                                    ByteArrayInputStream(ByteArray(0))
                                )
                            }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            view?.evaluateJavascript(
                                "window.__readAloudPreviewScene && window.__readAloudPreviewScene($activeSceneIndex);",
                                null
                            )
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?
                        ): Boolean {
                            if (!crashRecoveryScheduled[0]) {
                                crashRecoveryScheduled[0] = true
                                view?.post { recoveryKey++ }
                            }
                            return true
                        }
                    }
                    loadedHtmlRef[0] = safeHtml
                    loadDataWithBaseURL(null, safeHtml, "text/html", "UTF-8", null)
                    webViewHolder[0] = this
                }
            },
            update = { wv ->
                if (loadedHtmlRef[0] != safeHtml) {
                    loadedHtmlRef[0] = safeHtml
                    wv.loadDataWithBaseURL(null, safeHtml, "text/html", "UTF-8", null)
                } else {
                    wv.evaluateJavascript(
                        "window.__readAloudPreviewScene && window.__readAloudPreviewScene($activeSceneIndex);",
                        null
                    )
                }
            }
        )
    }
}

private fun previewHtmlForSafeLoad(runtimeHtml: String): String = runtimeHtml

private fun destroyPreviewWebViewSafely(wv: WebView) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_WAIVED, true)
        }
        wv.onPause()
        wv.stopLoading()
        (wv.parent as? ViewGroup)?.removeView(wv)
        wv.removeAllViews()
        wv.destroy()
    } catch (_: Throwable) {
    }
}


