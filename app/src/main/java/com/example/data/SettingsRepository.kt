package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppSettings
import com.example.model.AudioFormat
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "read_aloud_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SAVE_TREE_URI = stringPreferencesKey("save_tree_uri")
        val SAVE_FOLDER_NAME = stringPreferencesKey("save_folder_name")
        val PODCAST_MODE = booleanPreferencesKey("podcast_mode")
        val AUDIO_FORMAT = stringPreferencesKey("audio_format")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val SELECTED_VOICE = stringPreferencesKey("selected_voice")
        val HOST_VOICE = stringPreferencesKey("host_voice")
        val GUEST_VOICE = stringPreferencesKey("guest_voice")
        val CUSTOM_TEXT_PROMPT = stringPreferencesKey("custom_text_prompt")
        val CUSTOM_PODCAST_PROMPT = stringPreferencesKey("custom_podcast_prompt")
        val CUSTOM_VIDEO_PROMPT = stringPreferencesKey("custom_video_prompt")
        val VIDEO_THEME_ID = stringPreferencesKey("video_theme_id")
        val VIDEO_TRANSITION_KEY = stringPreferencesKey("video_transition_key")
        val VIDEO_TRANSITION_DURATION = floatPreferencesKey("video_transition_duration")
        val VIDEO_RESOLUTION_KEY = stringPreferencesKey("video_resolution_key")
        val VIDEO_FONT_SIZE = floatPreferencesKey("video_font_size")
        val VIDEO_SHOW_COUNTER = booleanPreferencesKey("video_show_counter")
        val VIDEO_SHOW_PROGRESS = booleanPreferencesKey("video_show_progress")
        val VIDEO_SCENE_COUNT = intPreferencesKey("video_scene_count")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let { name ->
            ThemeMode.entries.firstOrNull { it.name == name }
        } ?: ThemeMode.DARK

        val format = prefs[Keys.AUDIO_FORMAT]?.let { name ->
            AudioFormat.entries.firstOrNull { it.name == name }
        } ?: AudioFormat.M4A

        AppSettings(
            themeMode = theme,
            saveTreeUri = prefs[Keys.SAVE_TREE_URI],
            saveFolderDisplayName = prefs[Keys.SAVE_FOLDER_NAME] ?: "İndirilenler / ReadAloud",
            isPodcastModeEnabled = prefs[Keys.PODCAST_MODE] ?: false,
            audioFormat = format,
            speechRate = (prefs[Keys.SPEECH_RATE] ?: 1.0f).coerceIn(0.5f, 2.0f),
            speechPitch = (prefs[Keys.SPEECH_PITCH] ?: 1.0f).coerceIn(0.5f, 2.0f),
            selectedVoiceName = prefs[Keys.SELECTED_VOICE],
            hostVoiceName = prefs[Keys.HOST_VOICE],
            guestVoiceName = prefs[Keys.GUEST_VOICE],
            customTextPrompt = prefs[Keys.CUSTOM_TEXT_PROMPT],
            customPodcastPrompt = prefs[Keys.CUSTOM_PODCAST_PROMPT],
            customVideoPrompt = prefs[Keys.CUSTOM_VIDEO_PROMPT],
            videoThemeId = prefs[Keys.VIDEO_THEME_ID] ?: "midnight",
            videoTransitionKey = prefs[Keys.VIDEO_TRANSITION_KEY] ?: "crossfade",
            videoTransitionDurationSec = (prefs[Keys.VIDEO_TRANSITION_DURATION] ?: 0.4f).coerceIn(0.1f, 2.0f),
            videoResolutionKey = prefs[Keys.VIDEO_RESOLUTION_KEY] ?: "720p",
            videoFontSizeSp = (prefs[Keys.VIDEO_FONT_SIZE] ?: 32f).coerceIn(18f, 56f),
            videoShowCounter = prefs[Keys.VIDEO_SHOW_COUNTER] ?: true,
            videoShowProgressBar = prefs[Keys.VIDEO_SHOW_PROGRESS] ?: true,
            videoSceneCount = (prefs[Keys.VIDEO_SCENE_COUNT] ?: 0).let { count ->
                if (count <= 0) 0 else count.coerceIn(2, 20)
            }
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setSaveLocation(treeUri: Uri) {
        val displayName = extractReadableFolderName(treeUri)
        context.dataStore.edit {
            it[Keys.SAVE_TREE_URI] = treeUri.toString()
            it[Keys.SAVE_FOLDER_NAME] = displayName
        }
    }

    suspend fun setPodcastMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PODCAST_MODE] = enabled }
    }

    suspend fun setAudioFormat(format: AudioFormat) {
        context.dataStore.edit { it[Keys.AUDIO_FORMAT] = format.name }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.dataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setSpeechPitch(pitch: Float) {
        context.dataStore.edit { it[Keys.SPEECH_PITCH] = pitch.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setSelectedVoice(voiceName: String?) {
        context.dataStore.edit {
            if (voiceName == null) it.remove(Keys.SELECTED_VOICE)
            else it[Keys.SELECTED_VOICE] = voiceName
        }
    }

    suspend fun setHostVoice(voiceName: String?) {
        context.dataStore.edit {
            if (voiceName == null) it.remove(Keys.HOST_VOICE)
            else it[Keys.HOST_VOICE] = voiceName
        }
    }

    suspend fun setGuestVoice(voiceName: String?) {
        context.dataStore.edit {
            if (voiceName == null) it.remove(Keys.GUEST_VOICE)
            else it[Keys.GUEST_VOICE] = voiceName
        }
    }

    suspend fun setCustomTextPrompt(prompt: String?) {
        context.dataStore.edit {
            if (prompt.isNullOrBlank()) it.remove(Keys.CUSTOM_TEXT_PROMPT)
            else it[Keys.CUSTOM_TEXT_PROMPT] = prompt
        }
    }

    suspend fun setCustomPodcastPrompt(prompt: String?) {
        context.dataStore.edit {
            if (prompt.isNullOrBlank()) it.remove(Keys.CUSTOM_PODCAST_PROMPT)
            else it[Keys.CUSTOM_PODCAST_PROMPT] = prompt
        }
    }

    suspend fun setCustomVideoPrompt(prompt: String?) {
        context.dataStore.edit {
            if (prompt.isNullOrBlank()) it.remove(Keys.CUSTOM_VIDEO_PROMPT)
            else it[Keys.CUSTOM_VIDEO_PROMPT] = prompt
        }
    }

    suspend fun setVideoStyle(
        themeId: String,
        transitionKey: String,
        transitionDurationSec: Float,
        resolutionKey: String,
        fontSizeSp: Float,
        showCounter: Boolean,
        showProgressBar: Boolean,
        sceneCount: Int
    ) {
        context.dataStore.edit {
            it[Keys.VIDEO_THEME_ID] = themeId
            it[Keys.VIDEO_TRANSITION_KEY] = transitionKey
            it[Keys.VIDEO_TRANSITION_DURATION] = transitionDurationSec.coerceIn(0.1f, 2.0f)
            it[Keys.VIDEO_RESOLUTION_KEY] = resolutionKey
            it[Keys.VIDEO_FONT_SIZE] = fontSizeSp.coerceIn(18f, 56f)
            it[Keys.VIDEO_SHOW_COUNTER] = showCounter
            it[Keys.VIDEO_SHOW_PROGRESS] = showProgressBar
            it[Keys.VIDEO_SCENE_COUNT] = if (sceneCount <= 0) 0 else sceneCount.coerceIn(2, 20)
        }
    }

    private fun extractReadableFolderName(uri: Uri): String {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(uri)
            val cleaned = docId.substringAfter(':', docId)
            cleaned.ifBlank { uri.lastPathSegment ?: "Seçili Klasör" }
        } catch (_: Exception) {
            uri.lastPathSegment ?: "Seçili Klasör"
        }
    }
}
