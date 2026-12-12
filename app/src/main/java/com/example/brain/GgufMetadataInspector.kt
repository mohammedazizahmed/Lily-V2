package com.example.brain

import com.example.core.model.CompatibilityStatus
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

data class GgufInspectionResult(
    val isValidGguf: Boolean,
    val version: Int,
    val tensorCount: Long,
    val metadataCount: Long,
    val architecture: String,
    val modelName: String,
    val contextLength: Int,
    val fileTypeHint: String,
    val hasChatTemplate: Boolean,
    val tokenizerModel: String,
    val compatibilityStatus: CompatibilityStatus,
    val notes: String
)

/**
 * Pure-Kotlin binary GGUF v1/v2/v3 header & metadata parser.
 * Safely inspects architecture, context length, tokenizer, and chat template directly
 * from a stream without copying multi-gigabyte tensors or exhausting heap memory.
 */
object GgufMetadataInspector {
    private const val GGUF_MAGIC = 0x46554747 // "GGUF" little-endian
    private const val MAX_STRING_ALLOC_BYTES = 262_144L
    private const val MAX_STRING_SKIP_BYTES = 16_777_216L

    fun inspect(inputStream: InputStream, fallbackName: String): GgufInspectionResult {
        return try {
            val stream = DataInputStream(BufferedInputStream(inputStream, 16 * 1024))
            val magic = readIntLE(stream)
            if (magic != GGUF_MAGIC) {
                return GgufInspectionResult(
                    isValidGguf = false,
                    version = 0,
                    tensorCount = 0,
                    metadataCount = 0,
                    architecture = "unknown",
                    modelName = fallbackName,
                    contextLength = 0,
                    fileTypeHint = "Invalid header",
                    hasChatTemplate = false,
                    tokenizerModel = "unknown",
                    compatibilityStatus = CompatibilityStatus.CORRUPTED,
                    notes = "Not a valid GGUF binary (missing GGUF magic header)."
                )
            }

            val version = readIntLE(stream)
            if (version !in 1..3) {
                return GgufInspectionResult(
                    isValidGguf = false,
                    version = version,
                    tensorCount = 0,
                    metadataCount = 0,
                    architecture = "unknown",
                    modelName = fallbackName,
                    contextLength = 0,
                    fileTypeHint = "Unsupported version",
                    hasChatTemplate = false,
                    tokenizerModel = "unknown",
                    compatibilityStatus = CompatibilityStatus.INCOMPATIBLE,
                    notes = "Unsupported GGUF version $version (expected v1–v3)."
                )
            }

            val tensorCount = if (version == 1) readUInt32LE(stream) else readLongLE(stream)
            val kvCount = if (version == 1) readUInt32LE(stream) else readLongLE(stream)

            var architecture = "unknown"
            var modelName = fallbackName
            var contextLength = 2048
            var fileType = -1
            var hasChatTemplate = false
            var tokenizerModel = "unknown"

            val maxKvToScan = minOf(kvCount.coerceAtLeast(0L), 512L)
            try {
                for (i in 0 until maxKvToScan) {
                    val key = readGgufString(stream, version)
                    val valueType = readIntLE(stream)
                    val ok = when (key) {
                        "general.architecture" -> {
                            val pair = readValueAsString(stream, valueType, version)
                            pair.second?.let { architecture = it }
                            pair.first
                        }
                        "general.name" -> {
                            val pair = readValueAsString(stream, valueType, version)
                            pair.second?.let { modelName = it }
                            pair.first
                        }
                        "general.file_type" -> {
                            val pair = readValueAsInt(stream, valueType, version)
                            pair.second?.let { fileType = it }
                            pair.first
                        }
                        "tokenizer.ggml.model" -> {
                            val pair = readValueAsString(stream, valueType, version)
                            pair.second?.let { tokenizerModel = it }
                            pair.first
                        }
                        "tokenizer.chat_template" -> {
                            val pair = readValueAsString(stream, valueType, version)
                            if (!pair.second.isNullOrBlank()) hasChatTemplate = true
                            pair.first
                        }
                        else -> {
                            if (key.endsWith(".context_length")) {
                                val pair = readValueAsInt(stream, valueType, version)
                                pair.second?.let { contextLength = it }
                                pair.first
                            } else {
                                skipGgufValue(stream, valueType, version)
                            }
                        }
                    }
                    if (!ok) break
                }
            } catch (_: Throwable) {
                // Keep valid GGUF header and all metadata extracted prior to truncated/exotic KV entry
            }

            val fileTypeLabel = mapFileType(fileType)
            val notes = buildString {
                append("GGUF v$version verified ($tensorCount tensors, arch=$architecture, quant=$fileTypeLabel, ctx=$contextLength). ")
                if (!hasChatTemplate) {
                    append("Warning: no embedded tokenizer.chat_template found. ")
                }
                append("Metadata inspected only—LiteRT-LM (.litertlm) is the runnable on-device engine in this build.")
            }

            GgufInspectionResult(
                isValidGguf = true,
                version = version,
                tensorCount = tensorCount,
                metadataCount = kvCount,
                architecture = architecture,
                modelName = modelName,
                contextLength = contextLength,
                fileTypeHint = fileTypeLabel,
                hasChatTemplate = hasChatTemplate,
                tokenizerModel = tokenizerModel,
                compatibilityStatus = CompatibilityStatus.INSPECTED_RUNTIME_MISSING,
                notes = notes
            )
        } catch (_: EOFException) {
            GgufInspectionResult(
                isValidGguf = false,
                version = 0,
                tensorCount = 0,
                metadataCount = 0,
                architecture = "unknown",
                modelName = fallbackName,
                contextLength = 0,
                fileTypeHint = "Truncated",
                hasChatTemplate = false,
                tokenizerModel = "unknown",
                compatibilityStatus = CompatibilityStatus.CORRUPTED,
                notes = "GGUF file ended unexpectedly (truncated or corrupted)."
            )
        } catch (t: Throwable) {
            GgufInspectionResult(
                isValidGguf = false,
                version = 0,
                tensorCount = 0,
                metadataCount = 0,
                architecture = "unknown",
                modelName = fallbackName,
                contextLength = 0,
                fileTypeHint = "Error",
                hasChatTemplate = false,
                tokenizerModel = "unknown",
                compatibilityStatus = CompatibilityStatus.CORRUPTED,
                notes = "GGUF inspection error: ${t.message ?: t.javaClass.simpleName}"
            )
        }
    }

    private fun mapFileType(code: Int): String = when (code) {
        0 -> "F32"
        1 -> "F16"
        2 -> "Q4_0"
        3 -> "Q4_1"
        7 -> "Q8_0"
        8 -> "Q5_0"
        9 -> "Q5_1"
        10 -> "Q2_K"
        11 -> "Q3_K_S"
        12 -> "Q3_K_M"
        14 -> "Q4_K_S"
        15 -> "Q4_K_M"
        16 -> "Q5_K_S"
        17 -> "Q5_K_M"
        18 -> "Q6_K"
        else -> if (code >= 0) "Type#$code" else "Unknown"
    }

    private fun readValueAsString(stream: DataInputStream, type: Int, version: Int): Pair<Boolean, String?> {
        return if (type == 8) true to readGgufString(stream, version) else {
            val ok = skipGgufValue(stream, type, version)
            ok to null
        }
    }

    private fun readValueAsInt(stream: DataInputStream, type: Int, version: Int): Pair<Boolean, Int?> {
        return when (type) {
            4, 5 -> true to readIntLE(stream)
            0, 1 -> true to stream.readUnsignedByte()
            2, 3 -> true to readShortLE(stream).toInt()
            10, 11 -> true to readLongLE(stream).toInt()
            else -> {
                val ok = skipGgufValue(stream, type, version)
                ok to null
            }
        }
    }

    private fun skipGgufValue(stream: DataInputStream, type: Int, version: Int): Boolean {
        return when (type) {
            0, 1, 7 -> {
                stream.skipBytesFully(1L)
                true
            }
            2, 3 -> {
                stream.skipBytesFully(2L)
                true
            }
            4, 5, 6 -> {
                stream.skipBytesFully(4L)
                true
            }
            8 -> {
                skipGgufString(stream, version)
                true
            }
            9 -> { // ARRAY
                val elemType = readIntLE(stream)
                val count = if (version == 1) readUInt32LE(stream) else readLongLE(stream)
                if (count < 0L || count > 1_000_000L) return false
                for (i in 0 until count) {
                    if (!skipGgufValue(stream, elemType, version)) return false
                }
                true
            }
            10, 11, 12 -> {
                stream.skipBytesFully(8L)
                true
            }
            else -> false
        }
    }

    private fun readGgufString(stream: DataInputStream, version: Int): String {
        val len = if (version == 1) readUInt32LE(stream) else readLongLE(stream)
        require(len in 0..MAX_STRING_SKIP_BYTES) { "Invalid GGUF string length: $len" }
        if (len > MAX_STRING_ALLOC_BYTES) {
            stream.skipBytesFully(len)
            return ""
        }
        val bytes = ByteArray(len.toInt())
        stream.readFully(bytes)
        return String(bytes, StandardCharsets.UTF_8)
    }

    private fun skipGgufString(stream: DataInputStream, version: Int) {
        val len = if (version == 1) readUInt32LE(stream) else readLongLE(stream)
        require(len in 0..MAX_STRING_SKIP_BYTES) { "Invalid GGUF string length: $len" }
        stream.skipBytesFully(len)
    }

    private fun DataInputStream.skipBytesFully(count: Long) {
        var remaining = count
        while (remaining > 0L) {
            val chunk = minOf(remaining, Int.MAX_VALUE.toLong()).toInt()
            val skipped = skipBytes(chunk)
            if (skipped <= 0) {
                readByte()
                remaining--
            } else {
                remaining -= skipped
            }
        }
    }

    private fun readShortLE(stream: DataInputStream): Short {
        val b = ByteArray(2)
        stream.readFully(b)
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).short
    }

    private fun readIntLE(stream: DataInputStream): Int {
        val b = ByteArray(4)
        stream.readFully(b)
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).int
    }

    private fun readUInt32LE(stream: DataInputStream): Long {
        return readIntLE(stream).toLong() and 0xFFFFFFFFL
    }

    private fun readLongLE(stream: DataInputStream): Long {
        val b = ByteArray(8)
        stream.readFully(b)
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).long
    }
}
