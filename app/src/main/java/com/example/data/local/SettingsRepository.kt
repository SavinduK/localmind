package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppSettings
import com.example.data.model.BackendMode
import com.example.data.model.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "localmind_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val DEFAULT_BACKEND = stringPreferencesKey("default_backend")
        val THEME = stringPreferencesKey("theme_preference")
        val MAX_CONTEXT_TOKENS = intPreferencesKey("max_context_tokens")
        val TEMPERATURE = floatPreferencesKey("temperature")
        val TOP_K = intPreferencesKey("top_k")
        val TOP_P = floatPreferencesKey("top_p")
        val MAX_RESPONSE_LENGTH = intPreferencesKey("max_response_length")
        val RESOURCE_MONITOR_ENABLED = booleanPreferencesKey("resource_monitor_enabled")
        val AUTO_UNLOAD_BACKGROUND = booleanPreferencesKey("auto_unload_background")
        val LAST_LOADED_MODEL_ID = stringPreferencesKey("last_loaded_model_id")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            defaultBackendMode = prefs[Keys.DEFAULT_BACKEND]?.let {
                runCatching { BackendMode.valueOf(it) }.getOrNull()
            } ?: BackendMode.AUTO,
            themePreference = prefs[Keys.THEME]?.let {
                runCatching { ThemePreference.valueOf(it) }.getOrNull()
            } ?: ThemePreference.DARK,
            maxContextTokens = prefs[Keys.MAX_CONTEXT_TOKENS] ?: 4096,
            temperature = prefs[Keys.TEMPERATURE] ?: 0.7f,
            topK = prefs[Keys.TOP_K] ?: 40,
            topP = prefs[Keys.TOP_P] ?: 0.9f,
            maxResponseLength = prefs[Keys.MAX_RESPONSE_LENGTH] ?: 1024,
            resourceMonitorEnabled = prefs[Keys.RESOURCE_MONITOR_ENABLED] ?: true,
            autoUnloadOnBackground = prefs[Keys.AUTO_UNLOAD_BACKGROUND] ?: false
        )
    }

    val lastLoadedModelIdFlow: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[Keys.LAST_LOADED_MODEL_ID]
    }

    suspend fun setDefaultBackendMode(mode: BackendMode) {
        context.dataStore.edit { it[Keys.DEFAULT_BACKEND] = mode.name }
    }

    suspend fun setThemePreference(theme: ThemePreference) {
        context.dataStore.edit { it[Keys.THEME] = theme.name }
    }

    suspend fun setMaxContextTokens(tokens: Int) {
        context.dataStore.edit { it[Keys.MAX_CONTEXT_TOKENS] = tokens.coerceIn(512, 32768) }
    }

    suspend fun setTemperature(temperature: Float) {
        context.dataStore.edit { it[Keys.TEMPERATURE] = temperature.coerceIn(0f, 2f) }
    }

    suspend fun setTopK(topK: Int) {
        context.dataStore.edit { it[Keys.TOP_K] = topK.coerceIn(1, 200) }
    }

    suspend fun setTopP(topP: Float) {
        context.dataStore.edit { it[Keys.TOP_P] = topP.coerceIn(0.05f, 1.0f) }
    }

    suspend fun setMaxResponseLength(length: Int) {
        context.dataStore.edit { it[Keys.MAX_RESPONSE_LENGTH] = length.coerceIn(128, 8192) }
    }

    suspend fun setResourceMonitorEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.RESOURCE_MONITOR_ENABLED] = enabled }
    }

    suspend fun setAutoUnloadOnBackground(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_UNLOAD_BACKGROUND] = enabled }
    }

    suspend fun setLastLoadedModelId(modelId: String?) {
        context.dataStore.edit {
            if (modelId == null) it.remove(Keys.LAST_LOADED_MODEL_ID)
            else it[Keys.LAST_LOADED_MODEL_ID] = modelId
        }
    }
}
