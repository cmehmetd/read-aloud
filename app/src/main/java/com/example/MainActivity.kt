package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.AppTab
import com.example.model.ThemeMode
import com.example.ui.ReadAloudViewModel
import com.example.ui.components.ExportProgressBanner
import com.example.ui.components.ReadAloudBottomBar
import com.example.ui.screens.DocumentScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.PodcastScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VideoScreen
import com.example.ui.screens.VoiceTextScreen
import com.example.ui.theme.ReadAloudTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            ReadAloudApp()
        }
    }
}

@Composable
fun ReadAloudApp(
    viewModel: ReadAloudViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val useDarkTheme = when (uiState.settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val activity = context as? ComponentActivity
    LaunchedEffect(useDarkTheme) {
        activity?.enableEdgeToEdge(
            statusBarStyle = if (useDarkTheme) {
                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT
                )
            },
            navigationBarStyle = if (useDarkTheme) {
                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT
                )
            }
        )
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.onFilePicked(uri)
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.onExternalAudioPicked(uri)
        }
    }

    val videoScriptPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.onVideoScriptFilePicked(uri)
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.onSaveFolderPicked(treeUri)
        }
    }

    var pendingVideoExport by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        if (pendingVideoExport) {
            pendingVideoExport = false
            viewModel.exportMarkdownVideo()
        } else {
            viewModel.exportCurrentAudio()
        }
    }

    val triggerSaveWithNotificationCheck = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingVideoExport = false
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.exportCurrentAudio()
        }
    }

    val triggerVideoExportWithNotificationCheck = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingVideoExport = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.exportMarkdownVideo()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    BackHandler(enabled = uiState.activeTab != AppTab.VOICE) {
        viewModel.selectTab(AppTab.VOICE)
    }

    ReadAloudTheme(darkTheme = useDarkTheme) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                ReadAloudBottomBar(
                    activeTab = uiState.activeTab,
                    onSelectTab = viewModel::selectTab
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(innerPadding)
            ) {
                when (uiState.activeTab) {
                    AppTab.VOICE -> {
                        if (uiState.settings.isPodcastModeEnabled) {
                            PodcastScreen(
                                uiState = uiState,
                                onTopicChange = viewModel::updatePodcastTopic,
                                onScriptChange = viewModel::updatePodcastScript,
                                onSelectHostVoice = viewModel::setHostVoice,
                                onSelectGuestVoice = viewModel::setGuestVoice,
                                onPreviewVoice = viewModel::previewVoice,
                                onStopPreview = viewModel::stopVoicePreview,
                                onCopyPromptClick = viewModel::copyPodcastPromptToClipboard,
                                onPlayStopClick = viewModel::togglePlayPodcastTab,
                                onSaveClick = triggerSaveWithNotificationCheck
                            )
                        } else {
                            VoiceTextScreen(
                                uiState = uiState,
                                onTopicChange = viewModel::updateTextTopic,
                                onCopyPromptClick = viewModel::copyTextPromptToClipboard,
                                onTextChange = viewModel::updateInputText,
                                onSelectVoice = viewModel::setSelectedVoice,
                                onPreviewVoice = viewModel::previewVoice,
                                onStopPreview = viewModel::stopVoicePreview,
                                onPlayStopClick = viewModel::togglePlayTextTab,
                                onSaveClick = triggerSaveWithNotificationCheck,
                                onRateChange = viewModel::setSpeechRate,
                                onPitchChange = viewModel::setSpeechPitch
                            )
                        }
                    }

                    AppTab.DOCUMENT -> {
                        DocumentScreen(
                            uiState = uiState,
                            onPickFileClick = {
                                documentPickerLauncher.launch(
                                    arrayOf("text/plain", "application/pdf")
                                )
                            },
                            onClearFileClick = viewModel::clearSelectedFile,
                            onSelectVoice = viewModel::setSelectedVoice,
                            onPreviewVoice = viewModel::previewVoice,
                            onStopPreview = viewModel::stopVoicePreview,
                            onPlayStopClick = viewModel::togglePlayDocumentTab,
                            onSaveClick = triggerSaveWithNotificationCheck,
                            onRateChange = viewModel::setSpeechRate,
                            onPitchChange = viewModel::setSpeechPitch
                        )
                    }

                    AppTab.VIDEO -> {
                        VideoScreen(
                            uiState = uiState,
                            onTopicChange = viewModel::updateVideoTopic,
                            onCopyPromptClick = viewModel::copyVideoPromptToClipboard,
                            onScriptChange = viewModel::updateVideoScript,
                            onLoadSampleClick = viewModel::loadSampleVideoScript,
                            onPickScriptFileClick = {
                                videoScriptPickerLauncher.launch(
                                    arrayOf("text/html", "text/plain", "text/*", "application/octet-stream")
                                )
                            },
                            onUpdateVideoStyle = viewModel::updateVideoStyle,
                            onSelectVoice = viewModel::setSelectedVoice,
                            onPreviewVoice = viewModel::previewVoice,
                            onStopPreview = viewModel::stopVoicePreview,
                            onPlayStopPreviewClick = viewModel::togglePlayVideoPreview,
                            onExportVideoClick = triggerVideoExportWithNotificationCheck
                        )
                    }

                    AppTab.PLAYER -> {
                        PlayerScreen(
                            uiState = uiState,
                            onOpenAudioFileClick = {
                                audioPickerLauncher.launch(arrayOf("audio/*", "video/*"))
                            },
                            onRefreshTracksClick = viewModel::refreshSavedTracks,
                            onSelectTrack = viewModel::playSavedTrack,
                            onDeleteTrack = viewModel::deleteSavedTrack,
                            onTogglePlayPause = viewModel::togglePlayerPlayPause,
                            onSeekTo = viewModel::seekPlayerTo,
                            onSkipBy = viewModel::skipPlayerBy,
                            onStopClick = viewModel::stopPlayer,
                            onSpeedChange = viewModel::setPlayerSpeed,
                            onAttachVideoSurface = viewModel::attachVideoSurface
                        )
                    }

                    AppTab.SETTINGS -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            ExportProgressBanner(exportProgress = uiState.exportProgress)
                            SettingsScreen(
                                settings = uiState.settings,
                                onSelectThemeMode = viewModel::setThemeMode,
                                onPickSaveLocation = { folderPickerLauncher.launch(null) },
                                onTogglePodcastMode = viewModel::setPodcastMode,
                                onSelectAudioFormat = viewModel::setAudioFormat,
                                onSaveCustomTextPrompt = viewModel::setCustomTextPrompt,
                                onSaveCustomPodcastPrompt = viewModel::setCustomPodcastPrompt,
                                onSaveCustomVideoPrompt = viewModel::setCustomVideoPrompt,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}
