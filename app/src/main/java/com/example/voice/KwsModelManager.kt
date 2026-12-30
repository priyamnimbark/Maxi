package com.example.voice

import android.content.Context
import com.example.data.KwsModelInfo
import com.example.data.LogCategory
import com.example.data.MaxiRepository
import com.example.data.ModelDownloadState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Downloads, extracts, inspects, and prepares the official mobile INT8 sherpa-onnx KWS model:
 * sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01-mobile.tar.bz2
 *
 * File selection rule:
 * - encoder: MUST be .int8.onnx
 * - joiner: MUST be .int8.onnx
 * - decoder: prefer .int8.onnx, fall back to normal .onnx if int8 decoder is absent
 */
class KwsModelManager(
    private val context: Context,
    private val repository: MaxiRepository
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val modelRootDir: File
        get() = File(context.filesDir, MODEL_FOLDER_NAME).apply { mkdirs() }

    private val _downloadState = MutableStateFlow<ModelDownloadState>(ModelDownloadState.Idle)
    val downloadState: StateFlow<ModelDownloadState> = _downloadState.asStateFlow()

    private val _modelInfo = MutableStateFlow(inspectInstalledModel())
    val modelInfo: StateFlow<KwsModelInfo> = _modelInfo.asStateFlow()

    init {
        if (_modelInfo.value.isReady) {
            _downloadState.value = ModelDownloadState.Ready(_modelInfo.value)
        }
    }

    fun refreshModelInfo(): KwsModelInfo {
        val info = inspectInstalledModel()
        _modelInfo.value = info
        if (info.isReady) {
            _downloadState.value = ModelDownloadState.Ready(info)
        }
        return info
    }

    suspend fun refreshModelInfoAsync(): KwsModelInfo = withContext(Dispatchers.IO) {
        refreshModelInfo()
    }

    fun inspectInstalledModel(): KwsModelInfo {
        val root = modelRootDir
        val files = root.walkTopDown().filter { it.isFile }.toList()
        if (files.isEmpty()) return KwsModelInfo(isReady = false)

        val encoder = files.firstOrNull {
            it.name.contains("encoder", ignoreCase = true) && it.name.endsWith(".int8.onnx", ignoreCase = true)
        }
        val joiner = files.firstOrNull {
            it.name.contains("joiner", ignoreCase = true) && it.name.endsWith(".int8.onnx", ignoreCase = true)
        }
        // Decoder: prefer int8, accept normal .onnx when int8 decoder is not in archive
        val decoder = files.firstOrNull {
            it.name.contains("decoder", ignoreCase = true) && it.name.endsWith(".int8.onnx", ignoreCase = true)
        } ?: files.firstOrNull {
            it.name.contains("decoder", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true)
        }
        val tokens = files.firstOrNull { it.name.equals("tokens.txt", ignoreCase = true) }
        val bpeModel = files.firstOrNull { it.name.equals("bpe.model", ignoreCase = true) }
        val keywordsFile = File(tokens?.parentFile ?: root, KEYWORDS_FILE_NAME)

        val keywordsLine = if (keywordsFile.exists()) {
            keywordsFile.readText(Charsets.UTF_8).lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: ""
        } else {
            ""
        }

        val ready = encoder != null && joiner != null && decoder != null && tokens != null && keywordsLine.isNotEmpty()
        val totalBytes = files.sumOf { it.length() }

        val metaMethod = File(root, METHOD_META_FILE).takeIf { it.exists() }?.readText(Charsets.UTF_8)?.trim() ?: ""

        return KwsModelInfo(
            isReady = ready,
            encoderFile = encoder?.absolutePath ?: "",
            decoderFile = decoder?.absolutePath ?: "",
            joinerFile = joiner?.absolutePath ?: "",
            tokensFile = tokens?.absolutePath ?: "",
            bpeModelFile = bpeModel?.absolutePath,
            keywordsFile = keywordsFile.absolutePath,
            keywordsLine = keywordsLine,
            tokenizerMethod = metaMethod,
            totalSizeBytes = totalBytes
        )
    }

    suspend fun downloadAndPrepare(
        boostScore: Float,
        threshold: Float
    ): Result<KwsModelInfo> = withContext(Dispatchers.IO) {
        val archiveFile = File(context.cacheDir, ARCHIVE_NAME)
        try {
            repository.log(
                LogCategory.WAKE,
                "Downloading mobile INT8 KWS model",
                MODEL_DOWNLOAD_URL
            )
            _downloadState.value = ModelDownloadState.Downloading(0, 0f, 0f)

            val request = Request.Builder().url(MODEL_DOWNLOAD_URL).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code}: ${response.message}")
                }
                val body = response.body ?: throw IllegalStateException("Empty download response")
                val totalBytes = body.contentLength()
                val totalMb = if (totalBytes > 0) totalBytes / (1024f * 1024f) else 0f

                var downloaded = 0L
                var lastPct = -1
                body.byteStream().use { input ->
                    FileOutputStream(archiveFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val pct = if (totalBytes > 0) ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
                            if (pct != lastPct || totalBytes <= 0) {
                                lastPct = pct
                                _downloadState.value = ModelDownloadState.Downloading(
                                    progressPercent = pct,
                                    downloadedMb = downloaded / (1024f * 1024f),
                                    totalMb = totalMb
                                )
                            }
                        }
                    }
                }
            }

            _downloadState.value = ModelDownloadState.Extracting("Archive extract ho raha hai...")
            // Clean previous model files before extracting fresh archive
            modelRootDir.deleteRecursively()
            modelRootDir.mkdirs()

            extractTarBz2(archiveFile, modelRootDir)
            archiveFile.delete()

            _downloadState.value = ModelDownloadState.Extracting("keywords.txt generate ho raha hai...")
            val extractedFiles = modelRootDir.walkTopDown().filter { it.isFile }.toList()
            val encoder = extractedFiles.firstOrNull {
                it.name.contains("encoder", ignoreCase = true) && it.name.endsWith(".int8.onnx", ignoreCase = true)
            } ?: throw IllegalStateException("Archive me int8 encoder (.int8.onnx) nahi mila")

            val joiner = extractedFiles.firstOrNull {
                it.name.contains("joiner", ignoreCase = true) && it.name.endsWith(".int8.onnx", ignoreCase = true)
            } ?: throw IllegalStateException("Archive me int8 joiner (.int8.onnx) nahi mila")

            val decoder = extractedFiles.firstOrNull {
                it.name.contains("decoder", ignoreCase = true) && it.name.endsWith(".int8.onnx", ignoreCase = true)
            } ?: extractedFiles.firstOrNull {
                it.name.contains("decoder", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true)
            } ?: throw IllegalStateException("Archive me decoder (.int8.onnx ya .onnx) nahi mila")

            val tokens = extractedFiles.firstOrNull {
                it.name.equals("tokens.txt", ignoreCase = true)
            } ?: throw IllegalStateException("Archive me tokens.txt nahi mila")

            val bpeModel = extractedFiles.firstOrNull { it.name.equals("bpe.model", ignoreCase = true) }

            val info = generateKeywordsFile(
                phrase = WAKE_PHRASE,
                tokensFile = tokens,
                bpeModelFile = bpeModel,
                encoderFile = encoder,
                decoderFile = decoder,
                joinerFile = joiner,
                boostScore = boostScore,
                threshold = threshold
            )

            _modelInfo.value = info
            _downloadState.value = ModelDownloadState.Ready(info)
            Result.success(info)
        } catch (e: Exception) {
            archiveFile.delete()
            val errMsg = e.message ?: "Model download failed"
            _downloadState.value = ModelDownloadState.Failed(errMsg)
            repository.log(LogCategory.ERROR, "KWS model download failed", errMsg)
            Result.failure(e)
        }
    }

    suspend fun regenerateKeywords(
        boostScore: Float,
        threshold: Float
    ): Result<KwsModelInfo> = withContext(Dispatchers.IO) {
        val current = inspectInstalledModel()
        if (current.encoderFile.isEmpty() || current.tokensFile.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Model abhi download nahi hua hai"))
        }
        try {
            val info = generateKeywordsFile(
                phrase = WAKE_PHRASE,
                tokensFile = File(current.tokensFile),
                bpeModelFile = current.bpeModelFile?.let { File(it) },
                encoderFile = File(current.encoderFile),
                decoderFile = File(current.decoderFile),
                joinerFile = File(current.joinerFile),
                boostScore = boostScore,
                threshold = threshold
            )
            _modelInfo.value = info
            _downloadState.value = ModelDownloadState.Ready(info)
            Result.success(info)
        } catch (e: Exception) {
            repository.log(LogCategory.ERROR, "keywords.txt regeneration failed", e.message ?: "")
            Result.failure(e)
        }
    }

    private suspend fun generateKeywordsFile(
        phrase: String,
        tokensFile: File,
        bpeModelFile: File?,
        encoderFile: File,
        decoderFile: File,
        joinerFile: File,
        boostScore: Float,
        threshold: Float
    ): KwsModelInfo {
        val tokenization = SentencePieceTokenizer.tokenizeKeyword(
            phrase = phrase,
            tokensFile = tokensFile,
            bpeModelFile = bpeModelFile
        )
        if (tokenization.tokens.isEmpty()) {
            throw IllegalStateException("'$phrase' ke liye koi valid token nahi bana")
        }

        val boostStr = String.format(java.util.Locale.US, "%.2f", boostScore)
        val threshStr = String.format(java.util.Locale.US, "%.2f", threshold)
        val keywordsLine = "${tokenization.tokens.joinToString(" ")} :$boostStr #$threshStr @HELLO_MAXI"

        val keywordsFile = File(tokensFile.parentFile ?: modelRootDir, KEYWORDS_FILE_NAME)
        keywordsFile.writeText("$keywordsLine\n", Charsets.UTF_8)

        File(modelRootDir, METHOD_META_FILE).writeText(tokenization.method, Charsets.UTF_8)

        val logDetail = buildString {
            appendLine("Phrase: $phrase")
            appendLine("Method: ${tokenization.method}")
            if (tokenization.note.isNotEmpty()) appendLine("Note: ${tokenization.note}")
            appendLine("keywords.txt: $keywordsLine")
            appendLine("encoder: ${encoderFile.name}")
            appendLine("decoder: ${decoderFile.name}")
            appendLine("joiner: ${joinerFile.name}")
            append("bpe.model: ${bpeModelFile?.name ?: "NOT PRESENT"}")
        }
        repository.log(LogCategory.WAKE, "keywords.txt ready — verify line", logDetail)

        return inspectInstalledModel()
    }

    private fun extractTarBz2(archiveFile: File, targetDir: File) {
        val canonicalTarget = targetDir.canonicalPath
        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis).use { bis ->
                BZip2CompressorInputStream(bis).use { bzis ->
                    TarArchiveInputStream(bzis).use { tais ->
                        var entry = tais.nextEntry
                        val buffer = ByteArray(16 * 1024)
                        while (entry != null) {
                            val outFile = File(targetDir, entry.name)
                            // Guard against Zip Slip / path traversal in tar archives
                            if (!outFile.canonicalPath.startsWith(canonicalTarget + File.separator) &&
                                outFile.canonicalPath != canonicalTarget
                            ) {
                                throw SecurityException("Blocked unsafe tar entry: ${entry.name}")
                            }
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { out ->
                                    while (true) {
                                        val count = tais.read(buffer)
                                        if (count <= 0) break
                                        out.write(buffer, 0, count)
                                    }
                                }
                            }
                            entry = tais.nextEntry
                        }
                    }
                }
            }
        }
    }

    fun deleteModel() {
        modelRootDir.deleteRecursively()
        _modelInfo.value = KwsModelInfo(isReady = false)
        _downloadState.value = ModelDownloadState.Idle
    }

    companion object {
        const val WAKE_PHRASE = "HELLO MAXI"
        const val ARCHIVE_NAME = "sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01-mobile.tar.bz2"
        const val MODEL_DOWNLOAD_URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/kws-models/$ARCHIVE_NAME"
        const val MODEL_FOLDER_NAME = "sherpa_kws_mobile"
        const val KEYWORDS_FILE_NAME = "keywords.txt"
        const val METHOD_META_FILE = ".tokenizer_method"
    }
}
