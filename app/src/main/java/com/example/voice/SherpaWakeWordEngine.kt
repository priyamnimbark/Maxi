package com.example.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.example.data.KwsModelInfo
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Offline wake word engine powered by sherpa-onnx KeywordSpotter + AudioRecord (16kHz mono PCM).
 * Cleanly supports pausing (releasing AudioRecord) while Android SpeechRecognizer uses the mic.
 */
class SherpaWakeWordEngine(
    private val scope: CoroutineScope,
    private val onKeywordDetected: (String) -> Unit,
    private val onStatusLog: (String, String) -> Unit,
    private val onEngineError: (String) -> Unit
) {
    private var spotter: KeywordSpotter? = null
    private var stream: OnlineStream? = null
    private var audioJob: Job? = null
    private val paused = AtomicBoolean(false)
    private val running = AtomicBoolean(false)

    @SuppressLint("MissingPermission")
    fun start(modelInfo: KwsModelInfo, boostScore: Float, threshold: Float): Boolean {
        if (running.get()) {
            paused.set(false)
            return true
        }
        val fileChecks = buildModelDiagnostics(modelInfo)
        val missingFiles = fileChecks.filter { !it.second }
        if (!modelInfo.isReady || missingFiles.isNotEmpty()) {
            val detail = buildString {
                fileChecks.forEach { (label, exists, desc) ->
                    appendLine("$label: ${if (exists) "FOUND" else "MISSING"} ($desc)")
                }
            }.trim()
            onStatusLog("KWS model files check FAILED", detail)
            onEngineError("Wake word model incomplete (${missingFiles.size} file missing). Settings se re-download karo.")
            return false
        }

        val foundSummary = fileChecks.joinToString("\n") { (label, _, desc) -> "$label: FOUND ($desc)" }
        onStatusLog("KWS model files verified", foundSummary)

        return try {
            val encoderName = File(modelInfo.encoderFile).name
            val decoderName = File(modelInfo.decoderFile).name
            val joinerName = File(modelInfo.joinerFile).name

            val config = KeywordSpotterConfig(
                featConfig = FeatureConfig(
                    sampleRate = SAMPLE_RATE,
                    featureDim = FEATURE_DIM
                ),
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder = modelInfo.encoderFile,
                        decoder = modelInfo.decoderFile,
                        joiner = modelInfo.joinerFile
                    ),
                    tokens = modelInfo.tokensFile,
                    numThreads = 2,
                    debug = false,
                    provider = "cpu",
                    modelType = MODEL_TYPE
                ),
                maxActivePaths = 4,
                numTrailingBlanks = 1,
                keywordsScore = boostScore,
                keywordsThreshold = threshold,
                keywordsFile = modelInfo.keywordsFile
            )

            val kws = KeywordSpotter(assetManager = null, config = config)
            spotter = kws
            stream = kws.createStream()
            paused.set(false)
            running.set(true)

            onStatusLog(
                "KeywordSpotter created SUCCESS",
                "modelType=$MODEL_TYPE | boost=$boostScore | threshold=$threshold\nenc=$encoderName | dec=$decoderName | join=$joinerName\nkw=${modelInfo.keywordsLine}"
            )

            startAudioLoop()
            true
        } catch (t: Throwable) {
            // Catch UnsatisfiedLinkError / native errors and log exact class, message, and cause
            val causeText = t.cause?.let { " | cause=${it.javaClass.name}: ${it.message}" } ?: ""
            val detail = "modelType=$MODEL_TYPE | ${t.javaClass.name}: ${t.message ?: "no message"}$causeText"
            Log.e(TAG, "KeywordSpotter creation failed: $detail", t)
            release()
            onStatusLog("KeywordSpotter creation FAILED", detail)
            onEngineError("KeywordSpotter fail ($MODEL_TYPE): ${t.message ?: t.javaClass.simpleName}")
            false
        }
    }

    /**
     * Crash-safe dry-run init check for Self-Test: creates KeywordSpotter without starting
     * AudioRecord and immediately releases native resources.
     */
    fun dryRunInitCheck(
        modelInfo: KwsModelInfo,
        boostScore: Float,
        threshold: Float
    ): Result<String> {
        val fileChecks = buildModelDiagnostics(modelInfo)
        val missing = fileChecks.filter { !it.second }
        if (!modelInfo.isReady || missing.isNotEmpty()) {
            val missingNames = missing.joinToString(", ") { it.first }
            return Result.failure(IllegalStateException("Missing model files: $missingNames"))
        }

        var testSpotter: KeywordSpotter? = null
        var testStream: OnlineStream? = null
        return try {
            val config = KeywordSpotterConfig(
                featConfig = FeatureConfig(
                    sampleRate = SAMPLE_RATE,
                    featureDim = FEATURE_DIM
                ),
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder = modelInfo.encoderFile,
                        decoder = modelInfo.decoderFile,
                        joiner = modelInfo.joinerFile
                    ),
                    tokens = modelInfo.tokensFile,
                    numThreads = 2,
                    debug = false,
                    provider = "cpu",
                    modelType = MODEL_TYPE
                ),
                maxActivePaths = 4,
                numTrailingBlanks = 1,
                keywordsScore = boostScore,
                keywordsThreshold = threshold,
                keywordsFile = modelInfo.keywordsFile
            )
            testSpotter = KeywordSpotter(assetManager = null, config = config)
            testStream = testSpotter.createStream()
            val sizesMb = modelInfo.totalSizeBytes / (1024f * 1024f)
            Result.success(
                String.format(
                    java.util.Locale.US,
                    "KeywordSpotter init OK (%.1f MB, %s)",
                    sizesMb,
                    MODEL_TYPE
                )
            )
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(formatThrowable(t), t))
        } finally {
            try {
                testStream?.release()
            } catch (_: Throwable) {
            }
            try {
                testSpotter?.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun buildModelDiagnostics(info: KwsModelInfo): List<Triple<String, Boolean, String>> {
        fun check(label: String, path: String?): Triple<String, Boolean, String> {
            if (path.isNullOrBlank()) return Triple(label, false, "path empty")
            val f = File(path)
            return if (f.exists() && f.length() > 0L) {
                Triple(label, true, "${f.name}, ${f.length()} bytes")
            } else {
                Triple(label, false, "${f.name} missing or 0 bytes")
            }
        }
        return listOf(
            check("encoder", info.encoderFile),
            check("decoder", info.decoderFile),
            check("joiner", info.joinerFile),
            check("tokens.txt", info.tokensFile),
            check("keywords.txt", info.keywordsFile)
        )
    }

    @SuppressLint("MissingPermission")
    private fun startAudioLoop() {
        audioJob?.cancel()
        audioJob = scope.launch(Dispatchers.IO) {
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) {
                onEngineError("AudioRecord 16kHz buffer unavailable on this device.")
                running.set(false)
                return@launch
            }
            val bufferSize = maxOf(minBuf * 2, SAMPLE_RATE) // at least 0.5s buffer
            val shortChunk = ShortArray(CHUNK_SAMPLES)
            val floatChunk = FloatArray(CHUNK_SAMPLES)
            var audioRecord: AudioRecord? = null

            try {
                while (isActive && running.get()) {
                    if (paused.get()) {
                        // Release hardware mic completely so SpeechRecognizer can take exclusive control
                        audioRecord?.let {
                            try {
                                it.stop()
                            } catch (_: Exception) {
                            }
                            it.release()
                        }
                        audioRecord = null
                        kotlinx.coroutines.delay(100)
                        continue
                    }

                    if (audioRecord == null) {
                        val rec = try {
                            AudioRecord(
                                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                                SAMPLE_RATE,
                                AudioFormat.CHANNEL_IN_MONO,
                                AudioFormat.ENCODING_PCM_16BIT,
                                bufferSize
                            )
                        } catch (t: Throwable) {
                            val err = formatThrowable(t)
                            Log.e(TAG, "AudioRecord create failed: $err", t)
                            onStatusLog("AudioRecord create FAILED", err)
                            onEngineError("AudioRecord create fail: ${t.message ?: t.javaClass.simpleName}")
                            running.set(false)
                            return@launch
                        }
                        val initState = try {
                            rec.state
                        } catch (t: Throwable) {
                            val err = formatThrowable(t)
                            safeReleaseAudio(rec)
                            onStatusLog("AudioRecord state check FAILED", err)
                            onEngineError("AudioRecord state error: ${t.message ?: t.javaClass.simpleName}")
                            running.set(false)
                            return@launch
                        }
                        if (initState != AudioRecord.STATE_INITIALIZED) {
                            safeReleaseAudio(rec)
                            onStatusLog("AudioRecord init FAILED", "state=$initState, bufferSize=$bufferSize")
                            onEngineError("AudioRecord initialize nahi hua (state=$initState, mic busy ya permission missing).")
                            running.set(false)
                            return@launch
                        }
                        try {
                            rec.startRecording()
                            audioRecord = rec
                            onStatusLog(
                                "AudioRecord started SUCCESS",
                                "sampleRate=$SAMPLE_RATE Hz, mono PCM16, bufferSize=$bufferSize bytes, recordingState=${rec.recordingState}"
                            )
                        } catch (t: Throwable) {
                            val err = formatThrowable(t)
                            safeReleaseAudio(rec)
                            Log.e(TAG, "AudioRecord startRecording failed: $err", t)
                            onStatusLog("AudioRecord startRecording FAILED", err)
                            onEngineError("AudioRecord start fail: ${t.message ?: t.javaClass.simpleName}")
                            running.set(false)
                            return@launch
                        }
                    }

                    val readCount = try {
                        audioRecord.read(shortChunk, 0, shortChunk.size)
                    } catch (t: Throwable) {
                        val err = formatThrowable(t)
                        onStatusLog("AudioRecord read FAILED", err)
                        onEngineError("AudioRecord read fail: ${t.message ?: t.javaClass.simpleName}")
                        running.set(false)
                        return@launch
                    }
                    if (readCount > 0 && !paused.get()) {
                        for (i in 0 until readCount) {
                            floatChunk[i] = shortChunk[i] / 32768.0f
                        }
                        val kws = spotter
                        val st = stream
                        if (kws != null && st != null) {
                            try {
                                val samples = if (readCount == floatChunk.size) floatChunk else floatChunk.copyOf(readCount)
                                st.acceptWaveform(samples, SAMPLE_RATE)
                                while (kws.isReady(st)) {
                                    kws.decode(st)
                                }
                                val result = kws.getResult(st)
                                val keyword = result.keyword.trim()
                                if (keyword.isNotEmpty()) {
                                    onStatusLog("KWS keyword detected event", "keyword='$keyword' | modelType=$MODEL_TYPE")
                                    kws.reset(st)
                                    paused.set(true)
                                    onKeywordDetected(keyword)
                                }
                            } catch (t: Throwable) {
                                val err = formatThrowable(t)
                                Log.e(TAG, "KWS native decode error: $err", t)
                                onStatusLog("KWS native decode FAILED", err)
                                onEngineError("Wake word decode error: ${t.message ?: t.javaClass.simpleName}")
                                running.set(false)
                                return@launch
                            }
                        }
                    } else if (readCount < 0) {
                        onStatusLog("AudioRecord read error", "readCount=$readCount")
                    }
                }
            } catch (t: Throwable) {
                if (running.get()) {
                    val err = formatThrowable(t)
                    Log.e(TAG, "Wake word audio loop Throwable: $err", t)
                    onStatusLog("Wake word audio loop FAILED", err)
                    onEngineError("Wake word audio error: ${t.message ?: t.javaClass.simpleName}")
                }
                running.set(false)
            } finally {
                safeReleaseAudio(audioRecord)
            }
        }
    }

    private fun safeReleaseAudio(rec: AudioRecord?) {
        if (rec == null) return
        try {
            rec.stop()
        } catch (_: Throwable) {
        }
        try {
            rec.release()
        } catch (_: Throwable) {
        }
    }

    private fun formatThrowable(t: Throwable): String {
        val causeText = t.cause?.let { " | cause=${it.javaClass.name}: ${it.message}" } ?: ""
        return "${t.javaClass.name}: ${t.message ?: "no message"}$causeText"
    }

    fun pause() {
        paused.set(true)
    }

    fun resume() {
        if (running.get()) {
            paused.set(false)
        }
    }

    fun isRunning(): Boolean = running.get()

    fun release() {
        running.set(false)
        paused.set(true)
        audioJob?.cancel()
        audioJob = null
        try {
            stream?.release()
        } catch (_: Throwable) {
        }
        stream = null
        try {
            spotter?.release()
        } catch (_: Throwable) {
        }
        spotter = null
    }

    companion object {
        private const val TAG = "SherpaWakeWordEngine"
        private const val MODEL_TYPE = "zipformer2"
        private const val SAMPLE_RATE = 16000
        private const val FEATURE_DIM = 80
        private const val CHUNK_SAMPLES = 1600 // 100ms chunks at 16kHz
    }
}
