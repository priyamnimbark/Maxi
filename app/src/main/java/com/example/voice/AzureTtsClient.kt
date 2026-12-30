package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Azure Speech TTS REST API client using voice hi-IN-SwaraNeural.
 * Region and API key come exclusively from user-configured EncryptedSharedPreferences.
 */
class AzureTtsClient(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val ssmlMediaType = "application/ssml+xml; charset=utf-8".toMediaType()

    @Volatile
    private var mediaPlayer: MediaPlayer? = null

    suspend fun synthesizeAndPlay(
        apiKey: String,
        region: String,
        text: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        val cleanRegion = region.trim().lowercase()
        if (cleanKey.isEmpty() || cleanRegion.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Azure Speech key ya region set nahi hai"))
        }

        val url = "https://$cleanRegion.tts.speech.microsoft.com/cognitiveservices/v1"
        val safeText = escapeXml(text.trim())
        val ssml = """
            <speak version="1.0" xmlns="http://www.w3.org/2001/10/synthesis" xml:lang="hi-IN">
                <voice name="$VOICE_NAME">$safeText</voice>
            </speak>
        """.trimIndent()

        var audioFile: File? = null
        try {
            val request = Request.Builder()
                .url(url)
                .addHeader("Ocp-Apim-Subscription-Key", cleanKey)
                .addHeader("Content-Type", "application/ssml+xml")
                .addHeader("X-Microsoft-OutputFormat", "audio-24khz-48kbitrate-mono-mp3")
                .addHeader("User-Agent", "MaxiAIAndroid")
                .post(ssml.toRequestBody(ssmlMediaType))
                .build()

            val bytes = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Azure TTS HTTP ${response.code}: ${response.message}")
                }
                response.body?.bytes() ?: throw IllegalStateException("Azure TTS empty audio")
            }

            if (bytes.isEmpty()) {
                throw IllegalStateException("Azure TTS returned 0 bytes")
            }

            audioFile = File.createTempFile("maxi_tts_", ".mp3", context.cacheDir)
            audioFile.writeBytes(bytes)

            playFileBlocking(audioFile)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            audioFile?.delete()
        }
    }

    private suspend fun playFileBlocking(file: File): Result<Unit> = suspendCancellableCoroutine { cont ->
        stop()
        val player = MediaPlayer()
        mediaPlayer = player
        try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .build()
            )
            player.setDataSource(file.absolutePath)
            player.setOnCompletionListener {
                releasePlayer(player)
                if (cont.isActive) cont.resume(Result.success(Unit))
            }
            player.setOnErrorListener { _, what, extra ->
                releasePlayer(player)
                if (cont.isActive) {
                    cont.resume(
                        Result.failure(
                            IllegalStateException("MediaPlayer playback error (what=$what, extra=$extra)")
                        )
                    )
                }
                true
            }
            cont.invokeOnCancellation {
                releasePlayer(player)
            }
            player.prepare()
            player.start()
        } catch (e: Exception) {
            releasePlayer(player)
            if (cont.isActive) {
                val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                cont.resume(Result.failure(IllegalStateException("MediaPlayer prepare/start failed: $detail", e)))
            }
        }
    }

    fun stop() {
        val current = mediaPlayer
        mediaPlayer = null
        if (current != null) {
            releasePlayer(current)
        }
    }

    private fun releasePlayer(player: MediaPlayer) {
        try {
            if (player.isPlaying) player.stop()
        } catch (_: Exception) {
        }
        try {
            player.release()
        } catch (_: Exception) {
        }
        if (mediaPlayer === player) {
            mediaPlayer = null
        }
    }

    private fun escapeXml(input: String): String {
        return input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    companion object {
        const val VOICE_NAME = "hi-IN-SwaraNeural"
    }
}
