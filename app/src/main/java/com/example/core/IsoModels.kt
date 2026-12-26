package com.example.core

import java.util.Locale

enum class PaddingMode(val label: String, val description: String) {
    FULL("Full", "Rebuilds & strips unused trailing sectors beyond XDVDFS end"),
    PARTIAL("Partial", "Keeps aligned sector margin while trimming dead padding"),
    NONE("None", "Copies entire game partition untouched from offset to EOF"),
}

enum class IsoFormatType(val label: String, val gamePartitionOffset: Long) {
    XGD2("XGD2", 0x0FD90000L),
    XGD3("XGD3", 0x02080000L),
    XGD1("XGD1", 0x18300000L),
    XSF("XSF / XISO", 0x00000000L),
    RAW("Unknown / Raw", 0x00000000L),
}

enum class ConversionStatus(val label: String) {
    QUEUED("Queued"),
    PARSING("Inspecting"),
    CONVERTING("Converting"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled"),
    FAILED("Failed"),
}

data class XdvdfsEntryInfo(
    val path: String,
    val sector: Long,
    val size: Long,
    val isDirectory: Boolean,
)

data class IsoMetadata(
    val sourceUri: String,
    val fileName: String,
    val fileSize: Long,
    val formatType: IsoFormatType,
    val isValidXboxMedia: Boolean,
    val gamePartitionOffset: Long,
    val rootDirSector: Long = 0L,
    val rootDirSize: Long = 0L,
    val usedDataEndOffset: Long = 0L,
    val totalFiles: Int = 0,
    val totalDirectories: Int = 0,
    val hasDefaultXex: Boolean = false,
    val hasDefaultXbe: Boolean = false,
    val titleName: String,
    val titleId: String,
    val mediaId: String,
    val versionHex: String = "00000001",
    val baseVersionHex: String = "00000001",
    val platform: Int = 0,
    val executableType: Int = 0,
    val discNumber: Int = 1,
    val discCount: Int = 1,
    val savegameId: String = "00000000",
    val sampleEntries: List<XdvdfsEntryInfo> = emptyList(),
    val diagnosticNote: String = "",
    val truncatedEntryCount: Int = 0,
    val directoryReadFailures: Int = 0,
) {
    val gamePartitionSize: Long
        get() = (fileSize - gamePartitionOffset).coerceAtLeast(0L)

    fun estimateGod(paddingMode: PaddingMode): GodEstimate {
        val rawPayloadSize = when {
            !isValidXboxMedia -> fileSize
            paddingMode == PaddingMode.NONE -> gamePartitionSize
            paddingMode == PaddingMode.PARTIAL -> {
                val endWithMargin = (usedDataEndOffset + PARTIAL_TRIM_MARGIN_BYTES)
                    .coerceAtMost(gamePartitionSize)
                alignUp(endWithMargin.coerceAtLeast(MIN_PAYLOAD_BYTES.coerceAtMost(gamePartitionSize)), SVOD_BLOCK_SIZE.toLong())
            }
            else -> {
                val strictEnd = usedDataEndOffset.coerceAtLeast(MIN_PAYLOAD_BYTES.coerceAtMost(gamePartitionSize))
                    .coerceAtMost(gamePartitionSize)
                alignUp(strictEnd, SVOD_BLOCK_SIZE.toLong())
            }
        }.coerceAtLeast(SVOD_BLOCK_SIZE.toLong())

        val dataBlocks = (rawPayloadSize + SVOD_BLOCK_SIZE - 1) / SVOD_BLOCK_SIZE
        val l0Tables = (dataBlocks + BLOCKS_PER_L0 - 1) / BLOCKS_PER_L0
        val l1Tables = (l0Tables + L0_PER_L1 - 1) / L0_PER_L1
        val totalParts = ((l1Tables).coerceAtLeast(1)).toInt()
        val godDataBytes = (dataBlocks + l0Tables + l1Tables) * SVOD_BLOCK_SIZE.toLong()
        val totalGodBytes = godDataBytes + GOD_HEADER_SIZE.toLong()
        val savedBytes = (fileSize - totalGodBytes).coerceAtLeast(0L)
        val savedPercent = if (fileSize > 0) (savedBytes * 100f / fileSize).coerceIn(0f, 99.9f) else 0f

        return GodEstimate(
            payloadBytes = rawPayloadSize,
            totalGodBytes = totalGodBytes,
            savedBytes = savedBytes,
            savedPercent = savedPercent,
            dataBlockCount = dataBlocks,
            l0TableCount = l0Tables,
            partCount = totalParts,
        )
    }

    /** Standard 20-char/16-char container file name used inside 00007000/ */
    fun godContainerName(): String {
        val cleaned = mediaId.filter { it.isLetterOrDigit() }.uppercase(Locale.US)
        val discTag = String.format(Locale.US, "%02X", discNumber.coerceIn(1, 255))
        return if (cleaned.length >= 8) {
            cleaned.take(8) + titleId.take(8).uppercase(Locale.US) + discTag + "00"
        } else {
            (titleId.uppercase(Locale.US) + "00000000").take(8) + "00000000" + discTag + "00"
        }
    }

    companion object {
        const val SECTOR_SIZE = 2048
        const val SVOD_BLOCK_SIZE = 0x1000 // 4,096 bytes
        const val BLOCKS_PER_L0 = 0xCC // 204 data blocks per L0 hash table
        const val L0_PER_L1 = 0xCB // 203 L0 tables per L1 hash table (1 DataXXXX file)
        const val GOD_HEADER_SIZE = 0xB000 // 45,056 bytes LIVE container header
        const val PARTIAL_TRIM_MARGIN_BYTES = 8L * 1024L * 1024L
        const val MIN_PAYLOAD_BYTES = 0x10000L

        fun alignUp(value: Long, alignment: Long): Long {
            val rem = value % alignment
            return if (rem == 0L) value else value + (alignment - rem)
        }
    }
}

data class GodEstimate(
    val payloadBytes: Long,
    val totalGodBytes: Long,
    val savedBytes: Long,
    val savedPercent: Float,
    val dataBlockCount: Long,
    val l0TableCount: Long,
    val partCount: Int,
)

data class ConversionProgress(
    val jobId: String = "",
    val titleName: String = "",
    val status: ConversionStatus = ConversionStatus.QUEUED,
    val bytesProcessed: Long = 0L,
    val totalBytes: Long = 1L,
    val currentPart: Int = 0,
    val totalParts: Int = 1,
    val hashedBlocks: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = 0L,
    val rootHashHex: String = "",
    val outputSummary: String = "",
    val errorMessage: String = "",
    val logs: List<String> = emptyList(),
    val integrityWarnings: List<String> = emptyList(),
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesProcessed.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val percent: Int
        get() = (fraction * 100f).toInt().coerceIn(0, 100)
}

data class QueueItem(
    val id: String,
    val metadata: IsoMetadata,
    val paddingMode: PaddingMode,
    val createTitleFolder: Boolean,
    val verifySha1: Boolean,
    val outputTreeUri: String,
    val outputDisplayName: String,
    val status: ConversionStatus = ConversionStatus.QUEUED,
    val progressFraction: Float = 0f,
    val errorMessage: String = "",
)

object Formatters {
    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "-- MB/s"
        val mb = 1024.0 * 1024.0
        return if (bytesPerSec >= mb) {
            String.format(Locale.US, "%.1f MB/s", bytesPerSec / mb)
        } else {
            String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
        }
    }

    fun formatEta(seconds: Long): String {
        if (seconds <= 0L) return "--:--"
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return if (hrs > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    fun formatDurationMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(1L)
        return formatEta(totalSec)
    }

    fun ByteArray.toHexUpper(): String {
        val chars = "0123456789ABCDEF"
        val out = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            out[i * 2] = chars[v ushr 4]
            out[i * 2 + 1] = chars[v and 0x0F]
        }
        return String(out)
    }

    fun hexToBytes(hex: String, targetSize: Int): ByteArray {
        val cleaned = hex.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        val result = ByteArray(targetSize)
        val pairs = minOf(cleaned.length / 2, targetSize)
        for (i in 0 until pairs) {
            val byteVal = cleaned.substring(i * 2, i * 2 + 2).toIntOrNull(16) ?: 0
            result[i] = byteVal.toByte()
        }
        return result
    }

    fun cleanTitleFromFileName(fileName: String): String {
        return fileName
            .substringBeforeLast('.')
            .replace('_', ' ')
            .replace('.', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifEmpty { "Xbox 360 Title" }
    }
}
