package com.example.voice

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

/**
 * Pure Kotlin tokenizer for sherpa-onnx keyword spotting (keywords.txt).
 *
 * Strategy (in strict order):
 * 1. Parse SentencePiece `bpe.model` (ModelProto binary protobuf) if present:
 *    - model_type == 2 (BPE): highest-score adjacent pair merges
 *    - model_type == 1 (UNIGRAM): Viterbi DP maximum log-probability sequence
 *    Every emitted token is verified against `tokens.txt`.
 * 2. If `bpe.model` is missing or fails to parse (or produces unmapped tokens),
 *    fall back immediately to greedy longest-match directly over `tokens.txt`.
 */
object SentencePieceTokenizer {

    private const val WORD_BOUNDARY = '\u2581'
    private const val PIECE_TYPE_NORMAL = 1
    private const val PIECE_TYPE_USER_DEFINED = 4
    private const val MODEL_TYPE_UNIGRAM = 1
    private const val MODEL_TYPE_BPE = 2

    data class TokenizationResult(
        val tokens: List<String>,
        val method: String,
        val note: String = ""
    )

    private data class PieceEntry(
        val piece: String,
        val score: Float,
        val type: Int
    )

    private data class ParsedSpModel(
        val modelType: Int,
        val pieces: List<PieceEntry>
    )

    fun readTokensSet(tokensFile: File): Set<String> {
        val result = LinkedHashSet<String>()
        tokensFile.forEachLine(Charsets.UTF_8) { raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEachLine
            // tokens.txt rows are "<token> <id>" (separated by whitespace)
            val spaceIdx = line.lastIndexOf(' ')
            val tabIdx = line.lastIndexOf('\t')
            val sep = maxOf(spaceIdx, tabIdx)
            val token = if (sep > 0) line.substring(0, sep).trim() else line
            if (token.isNotEmpty() && !token.startsWith("<")) {
                result.add(token)
            }
        }
        return result
    }

    fun tokenizeKeyword(
        phrase: String,
        tokensFile: File,
        bpeModelFile: File?
    ): TokenizationResult {
        val validTokens = readTokensSet(tokensFile)
        val normalized = normalizePhrase(phrase)

        // Check if tokens.txt uses the SentencePiece U+2581 word-boundary prefix
        val usesBoundaryPrefix = validTokens.any { it.startsWith(WORD_BOUNDARY) }
        val input = if (usesBoundaryPrefix) normalized else phrase.trim().uppercase().replace(Regex("\\s+"), " ")

        if (bpeModelFile != null && bpeModelFile.exists() && bpeModelFile.length() > 0L) {
            try {
                val parsed = parseModelProto(bpeModelFile.readBytes())
                val spTokens = when (parsed.modelType) {
                    MODEL_TYPE_BPE -> encodeBpe(input, parsed.pieces)
                    MODEL_TYPE_UNIGRAM -> encodeUnigram(input, parsed.pieces)
                    else -> encodeBpe(input, parsed.pieces)
                }
                val methodName = when (parsed.modelType) {
                    MODEL_TYPE_BPE -> "bpe.model / BPE"
                    MODEL_TYPE_UNIGRAM -> "bpe.model / UNIGRAM"
                    else -> "bpe.model / type=${parsed.modelType}"
                }
                if (spTokens.isNotEmpty() && spTokens.all { it in validTokens }) {
                    return TokenizationResult(
                        tokens = spTokens,
                        method = methodName,
                        note = "All ${spTokens.size} tokens verified in tokens.txt"
                    )
                }
                val missing = spTokens.filterNot { it in validTokens }
                val fallback = encodeLongestMatch(phrase, validTokens, usesBoundaryPrefix)
                return TokenizationResult(
                    tokens = fallback,
                    method = "tokens.txt longest-match",
                    note = "$methodName had unmapped tokens $missing; switched to tokens.txt longest-match"
                )
            } catch (e: Exception) {
                val fallback = encodeLongestMatch(phrase, validTokens, usesBoundaryPrefix)
                return TokenizationResult(
                    tokens = fallback,
                    method = "tokens.txt longest-match",
                    note = "bpe.model parse failed (${e.message}); used tokens.txt longest-match"
                )
            }
        }

        val fallback = encodeLongestMatch(phrase, validTokens, usesBoundaryPrefix)
        return TokenizationResult(
            tokens = fallback,
            method = "tokens.txt longest-match",
            note = "bpe.model not present in archive; used tokens.txt longest-match"
        )
    }

    private fun normalizePhrase(phrase: String): String {
        val cleaned = phrase.trim().uppercase().replace(Regex("\\s+"), " ")
        return cleaned.split(" ")
            .filter { it.isNotEmpty() }
            .joinToString(separator = "") { "$WORD_BOUNDARY$it" }
    }

    private fun encodeBpe(normalized: String, pieces: List<PieceEntry>): List<String> {
        val scoreMap = HashMap<String, Float>(pieces.size * 2)
        for (p in pieces) {
            if (p.type == PIECE_TYPE_NORMAL || p.type == PIECE_TYPE_USER_DEFINED) {
                scoreMap[p.piece] = p.score
            }
        }
        val symbols = normalized.map { it.toString() }.toMutableList()
        while (symbols.size > 1) {
            var bestIdx = -1
            var bestScore = Float.NEGATIVE_INFINITY
            for (i in 0 until symbols.size - 1) {
                val merged = symbols[i] + symbols[i + 1]
                val s = scoreMap[merged]
                if (s != null && s > bestScore) {
                    bestScore = s
                    bestIdx = i
                }
            }
            if (bestIdx < 0) break
            symbols[bestIdx] = symbols[bestIdx] + symbols[bestIdx + 1]
            symbols.removeAt(bestIdx + 1)
        }
        return symbols
    }

    private fun encodeUnigram(normalized: String, pieces: List<PieceEntry>): List<String> {
        val scoreMap = HashMap<String, Float>(pieces.size * 2)
        var maxPieceLen = 1
        for (p in pieces) {
            if (p.type == PIECE_TYPE_NORMAL || p.type == PIECE_TYPE_USER_DEFINED) {
                scoreMap[p.piece] = p.score
                if (p.piece.length > maxPieceLen) maxPieceLen = p.piece.length
            }
        }

        val n = normalized.length
        val bestScore = FloatArray(n + 1) { Float.NEGATIVE_INFINITY }
        val prevIdx = IntArray(n + 1) { -1 }
        bestScore[0] = 0f

        for (i in 0 until n) {
            if (bestScore[i] == Float.NEGATIVE_INFINITY) continue
            val limit = min(n, i + maxPieceLen)
            for (j in i + 1..limit) {
                val sub = normalized.substring(i, j)
                val s = scoreMap[sub]
                if (s != null) {
                    val cand = bestScore[i] + s
                    if (cand > bestScore[j]) {
                        bestScore[j] = cand
                        prevIdx[j] = i
                    }
                }
            }
            // Allow single character fallback if unreachable
            if (prevIdx[i + 1] == -1 && bestScore[i] > Float.NEGATIVE_INFINITY) {
                bestScore[i + 1] = bestScore[i] - 100f
                prevIdx[i + 1] = i
            }
        }

        val out = ArrayList<String>()
        var cur = n
        while (cur > 0 && prevIdx[cur] >= 0) {
            val prev = prevIdx[cur]
            out.add(normalized.substring(prev, cur))
            cur = prev
        }
        return out.reversed()
    }

    /**
     * Greedy longest-match directly over tokens.txt vocabulary.
     */
    private fun encodeLongestMatch(
        phrase: String,
        validTokens: Set<String>,
        usesBoundaryPrefix: Boolean
    ): List<String> {
        val words = phrase.trim().uppercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val result = ArrayList<String>()
        val maxLen = validTokens.maxOfOrNull { it.length } ?: 8

        for (word in words) {
            val target = if (usesBoundaryPrefix) "$WORD_BOUNDARY$word" else word
            var pos = 0
            while (pos < target.length) {
                var matched: String? = null
                val endMax = min(target.length, pos + maxLen)
                for (end in endMax downTo pos + 1) {
                    val candidate = target.substring(pos, end)
                    if (candidate in validTokens) {
                        matched = candidate
                        pos = end
                        break
                    }
                }
                if (matched != null) {
                    result.add(matched)
                } else {
                    // Try matching without boundary prefix if single char wasn't found
                    val ch = target[pos].toString()
                    if (ch != WORD_BOUNDARY.toString() && ch in validTokens) {
                        result.add(ch)
                    } else if (ch != WORD_BOUNDARY.toString() && "$WORD_BOUNDARY$ch" in validTokens) {
                        result.add("$WORD_BOUNDARY$ch")
                    }
                    pos += 1
                }
            }
        }
        return result
    }

    // Minimal protobuf wire-format decoder for SentencePiece ModelProto
    private fun parseModelProto(bytes: ByteArray): ParsedSpModel {
        val pieces = ArrayList<PieceEntry>(1024)
        var modelType = MODEL_TYPE_UNIGRAM
        val reader = ProtoReader(bytes, 0, bytes.size)

        while (!reader.isAtEnd()) {
            val tag = reader.readVarint().toInt()
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x07
            when (fieldNumber) {
                1 -> {
                    // repeated SentencePiece pieces = 1
                    val len = reader.readVarint().toInt()
                    val sub = reader.slice(len)
                    pieces.add(parseSentencePiece(sub))
                }
                2 -> {
                    // TrainerSpec trainer_spec = 2
                    val len = reader.readVarint().toInt()
                    val sub = reader.slice(len)
                    val parsedType = parseTrainerSpecModelType(sub)
                    if (parsedType != 0) modelType = parsedType
                }
                else -> reader.skipField(wireType)
            }
        }
        return ParsedSpModel(modelType = modelType, pieces = pieces)
    }

    private fun parseSentencePiece(reader: ProtoReader): PieceEntry {
        var piece = ""
        var score = 0f
        var type = PIECE_TYPE_NORMAL
        while (!reader.isAtEnd()) {
            val tag = reader.readVarint().toInt()
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x07
            when (fieldNumber) {
                1 -> piece = reader.readString()
                2 -> score = reader.readFloat()
                3 -> type = reader.readVarint().toInt()
                else -> reader.skipField(wireType)
            }
        }
        return PieceEntry(piece = piece, score = score, type = type)
    }

    private fun parseTrainerSpecModelType(reader: ProtoReader): Int {
        var modelType = 0
        while (!reader.isAtEnd()) {
            val tag = reader.readVarint().toInt()
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x07
            when (fieldNumber) {
                // TrainerSpec.model_type = 3 (UNIGRAM=1, BPE=2, WORD=3, CHAR=4)
                3 -> modelType = reader.readVarint().toInt()
                else -> reader.skipField(wireType)
            }
        }
        return modelType
    }

    private class ProtoReader(
        private val data: ByteArray,
        private var pos: Int,
        private val end: Int
    ) {
        fun isAtEnd(): Boolean = pos >= end

        fun readVarint(): Long {
            var shift = 0
            var result = 0L
            while (shift < 64) {
                if (pos >= end) throw IllegalStateException("Unexpected EOF in protobuf varint")
                val b = data[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if ((b and 0x80) == 0) return result
                shift += 7
            }
            throw IllegalStateException("Malformed protobuf varint")
        }

        fun readFloat(): Float {
            if (pos + 4 > end) throw IllegalStateException("Unexpected EOF in protobuf float")
            val v = ByteBuffer.wrap(data, pos, 4).order(ByteOrder.LITTLE_ENDIAN).float
            pos += 4
            return v
        }

        fun readString(): String {
            val len = readVarint().toInt()
            if (pos + len > end) throw IllegalStateException("Unexpected EOF in protobuf string")
            val str = String(data, pos, len, Charsets.UTF_8)
            pos += len
            return str
        }

        fun slice(length: Int): ProtoReader {
            if (pos + length > end) throw IllegalStateException("Unexpected EOF in protobuf slice")
            val sub = ProtoReader(data, pos, pos + length)
            pos += length
            return sub
        }

        fun skipField(wireType: Int) {
            when (wireType) {
                0 -> readVarint() // varint
                1 -> {
                    if (pos + 8 > end) throw IllegalStateException("EOF skipping fixed64")
                    pos += 8
                }
                2 -> {
                    val len = readVarint().toInt()
                    if (pos + len > end) throw IllegalStateException("EOF skipping bytes")
                    pos += len
                }
                5 -> {
                    if (pos + 4 > end) throw IllegalStateException("EOF skipping fixed32")
                    pos += 4
                }
                else -> throw IllegalStateException("Unsupported protobuf wireType=$wireType")
            }
        }
    }
}
