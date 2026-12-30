package com.example.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Stores user-entered API keys and assistant flags inside EncryptedSharedPreferences
 * (AES256-SIV keys, AES256-GCM values backed by Android Keystore).
 */
class SecurePreferences(private val context: Context) {

    private val prefs: SharedPreferences = createEncryptedPrefs(context)
    private val _configFlow = MutableStateFlow(readConfig())
    val configFlow: StateFlow<ApiConfig> = _configFlow.asStateFlow()

    private fun createEncryptedPrefs(ctx: Context): SharedPreferences {
        return try {
            buildEncryptedPrefs(ctx)
        } catch (e: Exception) {
            // Keystore keyset corruption can happen after backup/restore or OEM updates;
            // wipe only the corrupted encrypted prefs file and recreate cleanly.
            Log.e(TAG, "EncryptedSharedPreferences init failed, recreating keyset", e)
            ctx.deleteSharedPreferences(PREFS_FILE)
            buildEncryptedPrefs(ctx)
        }
    }

    private fun buildEncryptedPrefs(ctx: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(ctx)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            ctx,
            PREFS_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private fun readConfig(): ApiConfig {
        return ApiConfig(
            geminiApiKey = prefs.getString(KEY_GEMINI_API, "") ?: "",
            geminiModel = prefs.getString(KEY_GEMINI_MODEL, ApiConfig.DEFAULT_GEMINI_MODEL)
                ?.ifBlank { ApiConfig.DEFAULT_GEMINI_MODEL }
                ?: ApiConfig.DEFAULT_GEMINI_MODEL,
            azureSpeechKey = prefs.getString(KEY_AZURE_SPEECH, "") ?: "",
            azureRegion = prefs.getString(KEY_AZURE_REGION, "") ?: "",
            youtubeApiKey = prefs.getString(KEY_YOUTUBE_API, "") ?: "",
            wakeWordEnabled = prefs.getBoolean(KEY_WAKE_WORD_ENABLED, false),
            overlayEnabled = prefs.getBoolean(KEY_OVERLAY_ENABLED, false),
            overlayXFraction = prefs.getFloat(KEY_OVERLAY_X_FRAC, 1.0f).coerceIn(0f, 1f),
            overlayYFraction = prefs.getFloat(KEY_OVERLAY_Y_FRAC, 0.35f).coerceIn(0f, 1f),
            kwsThreshold = prefs.getFloat(KEY_KWS_THRESHOLD, 0.25f),
            kwsBoostScore = prefs.getFloat(KEY_KWS_BOOST, 1.5f)
        )
    }

    suspend fun saveKeys(
        geminiApiKey: String,
        geminiModel: String,
        azureSpeechKey: String,
        azureRegion: String,
        youtubeApiKey: String
    ) = withContext(Dispatchers.IO) {
        val cleanModel = geminiModel.trim().ifBlank { ApiConfig.DEFAULT_GEMINI_MODEL }
        val cleanRegion = azureRegion.trim().lowercase()
        prefs.edit()
            .putString(KEY_GEMINI_API, geminiApiKey.trim())
            .putString(KEY_GEMINI_MODEL, cleanModel)
            .putString(KEY_AZURE_SPEECH, azureSpeechKey.trim())
            .putString(KEY_AZURE_REGION, cleanRegion)
            .putString(KEY_YOUTUBE_API, youtubeApiKey.trim())
            .apply()
        _configFlow.value = readConfig()
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        prefs.edit().putBoolean(KEY_WAKE_WORD_ENABLED, enabled).apply()
        _configFlow.value = readConfig()
    }

    suspend fun setOverlayEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        prefs.edit().putBoolean(KEY_OVERLAY_ENABLED, enabled).apply()
        _configFlow.value = readConfig()
    }

    suspend fun saveOverlayPosition(xFraction: Float, yFraction: Float) = withContext(Dispatchers.IO) {
        prefs.edit()
            .putFloat(KEY_OVERLAY_X_FRAC, xFraction.coerceIn(0f, 1f))
            .putFloat(KEY_OVERLAY_Y_FRAC, yFraction.coerceIn(0f, 1f))
            .apply()
        _configFlow.value = readConfig()
    }

    suspend fun setKwsTuning(boostScore: Float, threshold: Float) = withContext(Dispatchers.IO) {
        prefs.edit()
            .putFloat(KEY_KWS_BOOST, boostScore.coerceIn(0.5f, 4.0f))
            .putFloat(KEY_KWS_THRESHOLD, threshold.coerceIn(0.05f, 0.9f))
            .apply()
        _configFlow.value = readConfig()
    }

    fun getCurrentConfig(): ApiConfig = _configFlow.value

    companion object {
        private const val TAG = "SecurePreferences"
        private const val PREFS_FILE = "maxi_secure_keys"
        private const val KEY_GEMINI_API = "gemini_api_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_AZURE_SPEECH = "azure_speech_key"
        private const val KEY_AZURE_REGION = "azure_region"
        private const val KEY_YOUTUBE_API = "youtube_api_key"
        private const val KEY_WAKE_WORD_ENABLED = "wake_word_enabled"
        private const val KEY_OVERLAY_ENABLED = "overlay_enabled"
        private const val KEY_OVERLAY_X_FRAC = "overlay_x_fraction"
        private const val KEY_OVERLAY_Y_FRAC = "overlay_y_fraction"
        private const val KEY_KWS_THRESHOLD = "kws_threshold"
        private const val KEY_KWS_BOOST = "kws_boost"
    }
}
