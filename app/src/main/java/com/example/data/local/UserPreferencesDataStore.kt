package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.engine.DEFAULT_BATCH_SIZE
import com.example.engine.DEFAULT_STREAMING_UPDATE_INTERVAL_MS
import com.example.engine.clampBatchSize
import com.example.engine.clampStreamingUpdateIntervalMs
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "nucleo_preferences")

data class UserPreferences(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val showTokenTelemetry: Boolean = true,
    val defaultMaxTokens: Int = 4096,
    val kvCacheTypeK: String = "F16",
    val kvCacheTypeV: String = "F16",
    val flashAttentionMode: String = "ENABLED",
    val useJinjaTemplate: Boolean = true,
    val contextLength: Int = 8192,
    val batchSize: Int = DEFAULT_BATCH_SIZE,
    val threadCountOverride: Int = 0,
    val pinBigCoresAffinity: Boolean = true,
    val useExtraBufts: Boolean = true,
    val useMlock: Boolean = false,
    val streamingUpdateIntervalMs: Long = DEFAULT_STREAMING_UPDATE_INTERVAL_MS,
    val hasSavedInferenceDefaults: Boolean = false,
    val savedSystemPrompt: String = "",
    val savedTemperature: Float = 0.7f,
    val savedTopP: Float = 0.9f,
    val savedTopK: Int = 40,
    val savedRepeatPenalty: Float = 1.1f,
    val savedThinkingMode: String? = null,
    val termuxConnected: Boolean = false,
    val termuxAgentEnabled: Boolean = false,
    val termuxDefaultWorkdir: String = "/data/data/com.termux/files/home"
)

class UserPreferencesDataStore(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SHOW_TOKEN_TELEMETRY = booleanPreferencesKey("show_token_telemetry")
        val DEFAULT_MAX_TOKENS = intPreferencesKey("default_max_tokens")
        val KV_CACHE_TYPE_K = stringPreferencesKey("kv_cache_type_k")
        val KV_CACHE_TYPE_V = stringPreferencesKey("kv_cache_type_v")
        val FLASH_ATTENTION_MODE = stringPreferencesKey("flash_attention_mode")
        val USE_JINJA_TEMPLATE = booleanPreferencesKey("use_jinja_template")
        val CONTEXT_LENGTH = intPreferencesKey("context_length")
        val BATCH_SIZE = intPreferencesKey("batch_size")
        val THREAD_COUNT_OVERRIDE = intPreferencesKey("thread_count_override")
        val PIN_BIG_CORES_AFFINITY = booleanPreferencesKey("pin_big_cores_affinity")
        val USE_EXTRA_BUFTS = booleanPreferencesKey("use_extra_bufts")
        val USE_MLOCK = booleanPreferencesKey("use_mlock")
        val STREAMING_UPDATE_INTERVAL_MS = longPreferencesKey("streaming_update_interval_ms")
        val HAS_SAVED_INFERENCE_DEFAULTS = booleanPreferencesKey("has_saved_inference_defaults")
        val SAVED_SYSTEM_PROMPT = stringPreferencesKey("saved_system_prompt")
        val SAVED_TEMPERATURE = floatPreferencesKey("saved_temperature")
        val SAVED_TOP_P = floatPreferencesKey("saved_top_p")
        val SAVED_TOP_K = intPreferencesKey("saved_top_k")
        val SAVED_REPEAT_PENALTY = floatPreferencesKey("saved_repeat_penalty")
        val SAVED_THINKING_MODE = stringPreferencesKey("saved_thinking_mode")
        val TERMUX_CONNECTED = booleanPreferencesKey("termux_connected")
        val TERMUX_AGENT_ENABLED = booleanPreferencesKey("termux_agent_enabled")
        val TERMUX_DEFAULT_WORKDIR = stringPreferencesKey("termux_default_workdir")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: AppThemeMode.DARK.name
        val theme = runCatching { AppThemeMode.valueOf(themeStr) }.getOrDefault(AppThemeMode.DARK)
        UserPreferences(
            themeMode = theme,
            showTokenTelemetry = prefs[Keys.SHOW_TOKEN_TELEMETRY] ?: true,
            defaultMaxTokens = (prefs[Keys.DEFAULT_MAX_TOKENS] ?: 4096).coerceIn(256, 8192),
            kvCacheTypeK = prefs[Keys.KV_CACHE_TYPE_K] ?: "F16",
            kvCacheTypeV = prefs[Keys.KV_CACHE_TYPE_V] ?: "F16",
            flashAttentionMode = prefs[Keys.FLASH_ATTENTION_MODE] ?: "ENABLED",
            useJinjaTemplate = prefs[Keys.USE_JINJA_TEMPLATE] ?: true,
            contextLength = (prefs[Keys.CONTEXT_LENGTH] ?: 8192).coerceIn(4096, 131072),
            batchSize = clampBatchSize(prefs[Keys.BATCH_SIZE] ?: DEFAULT_BATCH_SIZE),
            threadCountOverride = (prefs[Keys.THREAD_COUNT_OVERRIDE] ?: 0).coerceIn(0, 16),
            pinBigCoresAffinity = prefs[Keys.PIN_BIG_CORES_AFFINITY] ?: true,
            useExtraBufts = prefs[Keys.USE_EXTRA_BUFTS] ?: true,
            useMlock = prefs[Keys.USE_MLOCK] ?: false,
            streamingUpdateIntervalMs = clampStreamingUpdateIntervalMs(
                prefs[Keys.STREAMING_UPDATE_INTERVAL_MS] ?: DEFAULT_STREAMING_UPDATE_INTERVAL_MS
            ),
            hasSavedInferenceDefaults = prefs[Keys.HAS_SAVED_INFERENCE_DEFAULTS] ?: false,
            savedSystemPrompt = prefs[Keys.SAVED_SYSTEM_PROMPT] ?: "",
            savedTemperature = (prefs[Keys.SAVED_TEMPERATURE] ?: 0.7f).coerceIn(0f, 2f),
            savedTopP = (prefs[Keys.SAVED_TOP_P] ?: 0.9f).coerceIn(0.1f, 1.0f),
            savedTopK = (prefs[Keys.SAVED_TOP_K] ?: 40).coerceIn(1, 100),
            savedRepeatPenalty = (prefs[Keys.SAVED_REPEAT_PENALTY] ?: 1.1f).coerceIn(1.0f, 1.5f),
            savedThinkingMode = prefs[Keys.SAVED_THINKING_MODE],
            termuxConnected = prefs[Keys.TERMUX_CONNECTED] ?: false,
            termuxAgentEnabled = prefs[Keys.TERMUX_AGENT_ENABLED] ?: false,
            termuxDefaultWorkdir = prefs[Keys.TERMUX_DEFAULT_WORKDIR]
                ?.takeIf { it.isNotBlank() }
                ?: "/data/data/com.termux/files/home"
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setShowTokenTelemetry(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_TOKEN_TELEMETRY] = enabled }
    }

    suspend fun setDefaultMaxTokens(maxTokens: Int) {
        context.dataStore.edit { it[Keys.DEFAULT_MAX_TOKENS] = maxTokens.coerceIn(256, 8192) }
    }

    suspend fun setStreamingUpdateIntervalMs(intervalMs: Long) {
        context.dataStore.edit {
            it[Keys.STREAMING_UPDATE_INTERVAL_MS] = clampStreamingUpdateIntervalMs(intervalMs)
        }
    }

    suspend fun setSavedInferenceDefaults(
        systemPrompt: String,
        temperature: Float,
        topP: Float,
        topK: Int,
        repeatPenalty: Float,
        maxTokens: Int
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.HAS_SAVED_INFERENCE_DEFAULTS] = true
            prefs[Keys.SAVED_SYSTEM_PROMPT] = systemPrompt.trim()
            prefs[Keys.SAVED_TEMPERATURE] = temperature.coerceIn(0f, 2f)
            prefs[Keys.SAVED_TOP_P] = topP.coerceIn(0.1f, 1.0f)
            prefs[Keys.SAVED_TOP_K] = topK.coerceIn(1, 100)
            prefs[Keys.SAVED_REPEAT_PENALTY] = repeatPenalty.coerceIn(1.0f, 1.5f)
            prefs[Keys.DEFAULT_MAX_TOKENS] = maxTokens.coerceIn(256, 8192)
        }
    }

    suspend fun setSavedThinkingMode(mode: String) {
        context.dataStore.edit { it[Keys.SAVED_THINKING_MODE] = mode }
    }

    suspend fun setTermuxConnection(connected: Boolean, agentEnabled: Boolean = connected) {
        context.dataStore.edit { prefs ->
            prefs[Keys.TERMUX_CONNECTED] = connected
            prefs[Keys.TERMUX_AGENT_ENABLED] = agentEnabled
        }
    }

    suspend fun setTermuxAgentEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TERMUX_AGENT_ENABLED] = enabled }
    }

    suspend fun setTermuxDefaultWorkdir(workdir: String) {
        val clean = workdir.trim().ifBlank { "/data/data/com.termux/files/home" }
        context.dataStore.edit { it[Keys.TERMUX_DEFAULT_WORKDIR] = clean }
    }

    suspend fun setEngineRuntimeSettings(
        kvCacheTypeK: String,
        kvCacheTypeV: String,
        flashAttentionMode: String,
        useJinjaTemplate: Boolean,
        contextLength: Int,
        batchSize: Int = DEFAULT_BATCH_SIZE,
        threadCountOverride: Int = 0,
        pinBigCoresAffinity: Boolean = true,
        useExtraBufts: Boolean = true,
        useMlock: Boolean = false
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.KV_CACHE_TYPE_K] = kvCacheTypeK
            prefs[Keys.KV_CACHE_TYPE_V] = kvCacheTypeV
            prefs[Keys.FLASH_ATTENTION_MODE] = flashAttentionMode
            prefs[Keys.USE_JINJA_TEMPLATE] = useJinjaTemplate
            prefs[Keys.CONTEXT_LENGTH] = contextLength.coerceIn(4096, 131072)
            prefs[Keys.BATCH_SIZE] = clampBatchSize(batchSize)
            prefs[Keys.THREAD_COUNT_OVERRIDE] = threadCountOverride.coerceIn(0, 16)
            prefs[Keys.PIN_BIG_CORES_AFFINITY] = pinBigCoresAffinity
            prefs[Keys.USE_EXTRA_BUFTS] = useExtraBufts
            prefs[Keys.USE_MLOCK] = useMlock
        }
    }
}
