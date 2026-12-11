package com.example.model

enum class AppTab {
    VOICE,
    DOCUMENT,
    VIDEO,
    PLAYER,
    SETTINGS
}

enum class ThemeMode(val label: String) {
    DARK("Koyu"),
    LIGHT("Açık"),
    SYSTEM("Sistem")
}

enum class AudioFormat(val label: String, val extension: String, val mimeType: String) {
    WAV("WAV", "wav", "audio/wav"),
    M4A("M4A", "m4a", "audio/mp4")
}

data class LocalVoiceOption(
    val name: String,
    val languageTag: String,
    val languageCode: String,
    val languageDisplayName: String,
    val localeLabel: String,
    val isOffline: Boolean
)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val saveTreeUri: String? = null,
    val saveFolderDisplayName: String = "İndirilenler / ReadAloud",
    val isPodcastModeEnabled: Boolean = false,
    val audioFormat: AudioFormat = AudioFormat.M4A,
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val selectedVoiceName: String? = null,
    val hostVoiceName: String? = null,
    val guestVoiceName: String? = null,
    val customTextPrompt: String? = null,
    val customPodcastPrompt: String? = null,
    val customVideoPrompt: String? = null,
    val videoThemeId: String = "midnight",
    val videoTransitionKey: String = "crossfade",
    val videoTransitionDurationSec: Float = 0.4f,
    val videoResolutionKey: String = "720p",
    val videoFontSizeSp: Float = 32f,
    val videoShowCounter: Boolean = true,
    val videoShowProgressBar: Boolean = true,
    val videoSceneCount: Int = 0
)

data class PodcastTurn(
    val isHost: Boolean,
    val text: String
)

data class ExportProgressState(
    val isExporting: Boolean = false,
    val statusText: String = "",
    val progress: Float = 0f
)

data class AudioTrackItem(
    val uriString: String,
    val title: String,
    val subtitle: String,
    val isUserDeletable: Boolean = false,
    val isVideo: Boolean = false
)

data class PlayerPlaybackState(
    val currentTrack: AudioTrackItem? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0
)

data class ReadAloudUiState(
    val activeTab: AppTab = AppTab.VOICE,
    val settings: AppSettings = AppSettings(),
    val availableVoices: List<LocalVoiceOption> = emptyList(),
    val isTtsReady: Boolean = false,
    val textTopic: String = "",
    val inputText: String = "",
    val selectedFileName: String? = null,
    val extractedFileText: String = "",
    val isParsingFile: Boolean = false,
    val podcastTopic: String = "",
    val podcastScript: String = "",
    val videoTopic: String = "",
    val videoMarkdownScript: String = "",
    val activeVideoSlideIndex: Int? = null,
    val isPlaying: Boolean = false,
    val previewingVoiceName: String? = null,
    val exportProgress: ExportProgressState = ExportProgressState(),
    val activeSpeakerLabel: String? = null,
    val savedTracks: List<AudioTrackItem> = emptyList(),
    val isLoadingTracks: Boolean = false,
    val playerState: PlayerPlaybackState = PlayerPlaybackState()
)
