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
import java.security.GeneralSecurityException

/**
 * Stores user-entered API keys and assistant flags inside EncryptedSharedPreferences
 * (AES256-SIV keys, AES256-GCM values backed by Android Keystore).
 */
class SecurePreferences(private val context: Context) {

    private val lock = Any()
    private var prefs: SharedPreferences? = createEncryptedPrefs(context)
    private val _configFlow = MutableStateFlow(readConfig())
    val configFlow: StateFlow<ApiConfig> = _configFlow.asStateFlow()

    private fun createEncryptedPrefs(ctx: Context): SharedPreferences? {
        return try {
            buildEncryptedPrefs(ctx)
        } catch (e: GeneralSecurityException) {
            // Keystore keyset corruption can happen after backup/restore or OEM updates;
            // wipe only the corrupted encrypted prefs file and retry once cleanly.
            Log.e(TAG, "EncryptedSharedPreferences keyset error, recreating once", e)
            try {
                ctx.deleteSharedPreferences(PREFS_FILE)
                buildEncryptedPrefs(ctx)
            } catch (retryError: Exception) {
                Log.e(TAG, "EncryptedSharedPreferences recreate failed; using in-memory config only", retryError)
                null
            }
        } catch (e: Exception) {
            // Never delete saved encrypted keys or fall back to plaintext on transient errors.
            Log.e(TAG, "EncryptedSharedPreferences init failed; using in-memory config only", e)
            null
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
        val p = prefs ?: return ApiConfig()
        return ApiConfig(
            geminiApiKey = p.getString(KEY_GEMINI_API, "") ?: "",
            geminiModel = p.getString(KEY_GEMINI_MODEL, ApiConfig.DEFAULT_GEMINI_MODEL)
                ?.ifBlank { ApiConfig.DEFAULT_GEMINI_MODEL }
                ?: ApiConfig.DEFAULT_GEMINI_MODEL,
            azureSpeechKey = p.getString(KEY_AZURE_SPEECH, "") ?: "",
            azureRegion = p.getString(KEY_AZURE_REGION, "") ?: "",
            youtubeApiKey = p.getString(KEY_YOUTUBE_API, "") ?: "",
            wakeWordEnabled = p.getBoolean(KEY_WAKE_WORD_ENABLED, false),
            overlayEnabled = p.getBoolean(KEY_OVERLAY_ENABLED, false),
            overlayXFraction = p.getFloat(KEY_OVERLAY_X_FRAC, 1.0f).coerceIn(0f, 1f),
            overlayYFraction = p.getFloat(KEY_OVERLAY_Y_FRAC, 0.35f).coerceIn(0f, 1f),
            kwsThreshold = p.getFloat(KEY_KWS_THRESHOLD, 0.25f),
            kwsBoostScore = p.getFloat(KEY_KWS_BOOST, 1.5f),
            maxiStyle = p.getString(KEY_MAXI_STYLE, "AUTO")?.ifBlank { "AUTO" } ?: "AUTO",
            hapticFeedbackEnabled = p.getBoolean(KEY_HAPTIC_ENABLED, true),
            reducedMotion = p.getBoolean(KEY_REDUCED_MOTION, false)
        )
    }

    suspend fun saveKeys(
        geminiApiKey: String,
        geminiModel: String,
        azureSpeechKey: String,
        azureRegion: String,
        youtubeApiKey: String
    ) = withContext(Dispatchers.IO) {
        val cleanGemini = geminiApiKey.trim()
        val cleanModel = geminiModel.trim().ifBlank { ApiConfig.DEFAULT_GEMINI_MODEL }
        val cleanAzure = azureSpeechKey.trim()
        val cleanRegion = azureRegion.trim().lowercase()
        val cleanYoutube = youtubeApiKey.trim()
        synchronized(lock) {
            val p = prefs
            if (p != null) {
                p.edit()
                    .putString(KEY_GEMINI_API, cleanGemini)
                    .putString(KEY_GEMINI_MODEL, cleanModel)
                    .putString(KEY_AZURE_SPEECH, cleanAzure)
                    .putString(KEY_AZURE_REGION, cleanRegion)
                    .putString(KEY_YOUTUBE_API, cleanYoutube)
                    .apply()
                _configFlow.value = readConfig()
            } else {
                _configFlow.value = _configFlow.value.copy(
                    geminiApiKey = cleanGemini,
                    geminiModel = cleanModel,
                    azureSpeechKey = cleanAzure,
                    azureRegion = cleanRegion,
                    youtubeApiKey = cleanYoutube
                )
            }
        }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val p = prefs
            if (p != null) {
                p.edit().putBoolean(KEY_WAKE_WORD_ENABLED, enabled).apply()
                _configFlow.value = readConfig()
            } else {
                _configFlow.value = _configFlow.value.copy(wakeWordEnabled = enabled)
            }
        }
    }

    suspend fun setOverlayEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val p = prefs
            if (p != null) {
                p.edit().putBoolean(KEY_OVERLAY_ENABLED, enabled).apply()
                _configFlow.value = readConfig()
            } else {
                _configFlow.value = _configFlow.value.copy(overlayEnabled = enabled)
            }
        }
    }

    suspend fun saveOverlayPosition(xFraction: Float, yFraction: Float) = withContext(Dispatchers.IO) {
        val clampedX = xFraction.coerceIn(0f, 1f)
        val clampedY = yFraction.coerceIn(0f, 1f)
        synchronized(lock) {
            val p = prefs
            if (p != null) {
                p.edit()
                    .putFloat(KEY_OVERLAY_X_FRAC, clampedX)
                    .putFloat(KEY_OVERLAY_Y_FRAC, clampedY)
                    .apply()
                _configFlow.value = readConfig()
            } else {
                _configFlow.value = _configFlow.value.copy(
                    overlayXFraction = clampedX,
                    overlayYFraction = clampedY
                )
            }
        }
    }

    suspend fun setKwsTuning(boostScore: Float, threshold: Float) = withContext(Dispatchers.IO) {
        val clampedBoost = boostScore.coerceIn(0.5f, 4.0f)
        val clampedThreshold = threshold.coerceIn(0.05f, 0.9f)
        synchronized(lock) {
            val p = prefs
            if (p != null) {
                p.edit()
                    .putFloat(KEY_KWS_BOOST, clampedBoost)
                    .putFloat(KEY_KWS_THRESHOLD, clampedThreshold)
                    .apply()
                _configFlow.value = readConfig()
            } else {
                _configFlow.value = _configFlow.value.copy(
                    kwsBoostScore = clampedBoost,
                    kwsThreshold = clampedThreshold
                )
            }
        }
    }

    suspend fun setMaxiStyle(styleName: String) = withContext(Dispatchers.IO) {
        val cleanStyle = styleName.ifBlank { "AUTO" }
        synchronized(lock) {
            val p = prefs
            if (p != null) {
                p.edit().putString(KEY_MAXI_STYLE, cleanStyle).apply()
                _configFlow.value = readConfig()
            } else {
                _configFlow.value = _configFlow.value.copy(maxiStyle = cleanStyle)
            }
        }
    }

    suspend fun setHapticFeedbackEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val p = prefs
            if (p != null) {
                p.edit().putBoolean(KEY_HAPTIC_ENABLED, enabled).apply()
                _configFlow.value = readConfig()
            } else {
                _configFlow.value = _configFlow.value.copy(hapticFeedbackEnabled = enabled)
            }
        }
    }

    suspend fun setReducedMotion(enabled: Boolean) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val p = prefs
            if (p != null) {
                p.edit().putBoolean(KEY_REDUCED_MOTION, enabled).apply()
                _configFlow.value = readConfig()
            } else {
                _configFlow.value = _configFlow.value.copy(reducedMotion = enabled)
            }
        }
    }

    fun getCurrentConfig(): ApiConfig = _configFlow.value

    /**
     * Verifies EncryptedSharedPreferences read/write integrity using an isolated dummy key.
     * Never reads, modifies, or deletes any real API key.
     */
    suspend fun runSelfTestDummyRoundTrip(): Result<Unit> = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val p = prefs ?: return@withContext Result.failure(
                IllegalStateException("EncryptedSharedPreferences unavailable (in-memory fallback active)")
            )
            val dummyKey = "__selftest_dummy_key"
            val probeValue = "probe_${System.currentTimeMillis()}"
            try {
                p.edit().putString(dummyKey, probeValue).commit()
                val readBack = p.getString(dummyKey, null)
                if (readBack != probeValue) {
                    return@withContext Result.failure(
                        IllegalStateException("Read-back value mismatch")
                    )
                }
                Result.success(Unit)
            } catch (t: Throwable) {
                Result.failure(t)
            } finally {
                try {
                    p.edit().remove(dummyKey).commit()
                } catch (_: Throwable) {
                }
            }
        }
    }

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
        private const val KEY_MAXI_STYLE = "maxi_style"
        private const val KEY_HAPTIC_ENABLED = "haptic_feedback_enabled"
        private const val KEY_REDUCED_MOTION = "reduced_motion"
    }
}
