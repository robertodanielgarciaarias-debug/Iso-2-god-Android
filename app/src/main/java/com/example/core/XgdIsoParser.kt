package com.example.core

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.core.Formatters.toHexUpper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.Locale

class XgdIsoParser(private val context: Context) {

    companion object {
        private val XDVDFS_MAGIC = "MICROSOFT*XBOX*MEDIA".toByteArray(Charsets.US_ASCII)
        private val XEX2_MAGIC = "XEX2".toByteArray(Charsets.US_ASCII)
        private const val SECTOR_SIZE = 2048L
        private const val VOLUME_DESCRIPTOR_OFFSET = 32L * SECTOR_SIZE
        private const val OPT_HEADER_EXECUTION_INFO = 0x00040006
        private const val MAX_WALK_NODES = 8000
        private const val MAX_SAMPLE_ENTRIES = 24
        private val SCAN_FORMATS = listOf(
            IsoFormatType.XGD2,
            IsoFormatType.XGD3,
            IsoFormatType.XGD1,
            IsoFormatType.XSF,
        )
    }

    suspend fun parseUri(uri: Uri): IsoMetadata = withContext(Dispatchers.IO) {
        val (displayName, queriedSize) = queryDisplayNameAndSize(uri)
        val fallbackTitle = Formatters.cleanTitleFromFileName(displayName)

        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                val actualSize = if (channel.size() > 0L) channel.size() else queriedSize
                parseChannel(
                    channel = channel,
                    sourceUri = uri.toString(),
                    fileName = displayName,
                    fileSize = actualSize,
                    fallbackTitle = fallbackTitle,
                )
            }
        } ?: IsoMetadata(
            sourceUri = uri.toString(),
            fileName = displayName,
            fileSize = queriedSize,
            formatType = IsoFormatType.RAW,
            isValidXboxMedia = false,
            gamePartitionOffset = 0L,
            titleName = fallbackTitle,
            titleId = deriveFallbackId(displayName),
            mediaId = deriveFallbackId(displayName + "_MEDIA"),
            diagnosticNote = "Could not open seekable file descriptor for this URI.",
        )
    }

    private fun parseChannel(
        channel: FileChannel,
        sourceUri: String,
        fileName: String,
        fileSize: Long,
        fallbackTitle: String,
    ): IsoMetadata {
        val detected = SCAN_FORMATS.firstOrNull { format ->
            val descOffset = format.gamePartitionOffset + VOLUME_DESCRIPTOR_OFFSET
            if (descOffset + 28L > fileSize) return@firstOrNull false
            val magicBuf = readBytes(channel, descOffset, XDVDFS_MAGIC.size)
            magicBuf.contentEquals(XDVDFS_MAGIC)
        }

        if (detected == null) {
            return IsoMetadata(
                sourceUri = sourceUri,
                fileName = fileName,
                fileSize = fileSize,
                formatType = IsoFormatType.RAW,
                isValidXboxMedia = false,
                gamePartitionOffset = 0L,
                usedDataEndOffset = fileSize,
                titleName = fallbackTitle,
                titleId = deriveFallbackId(fileName),
                mediaId = deriveFallbackId(fileName + "_MID"),
                diagnosticNote = "No MICROSOFT*XBOX*MEDIA descriptor found at XGD1/XGD2/XGD3/XSF offsets. You can still inspect or edit IDs manually before packaging.",
            )
        }

        val gameOffset = detected.gamePartitionOffset
        val descHeader = readBytes(channel, gameOffset + VOLUME_DESCRIPTOR_OFFSET + 20L, 8)
        val headerBuf = ByteBuffer.wrap(descHeader).order(ByteOrder.LITTLE_ENDIAN)
        val rootDirSector = headerBuf.int.toLong() and 0xFFFFFFFFL
        val rootDirSize = headerBuf.int.toLong() and 0xFFFFFFFFL

        var maxEndOffset = (rootDirSector * SECTOR_SIZE) + rootDirSize
        var fileCount = 0
        var dirCount = 0
        var xexSector = -1L
        var xexSize = 0L
        var hasXbe = false
        val samples = mutableListOf<XdvdfsEntryInfo>()

        val queue = ArrayDeque<Triple<Long, Long, String>>()
        if (rootDirSize in 1L..(16L * 1024L * 1024L)) {
            queue.add(Triple(rootDirSector, rootDirSize, ""))
        }

        var walkedDirs = 0
        var truncatedEntries = 0
        var directoryReadFailures = 0
        while (queue.isNotEmpty() && walkedDirs < 512) {
            walkedDirs++
            val (dirSector, dirSize, prefix) = queue.removeFirst()
            val dirOffset = gameOffset + (dirSector * SECTOR_SIZE)
            if (dirOffset + dirSize > fileSize) {
                directoryReadFailures++
                continue
            }

            val dirBytes = readBytes(channel, dirOffset, dirSize.toInt())
            if (dirBytes.size < dirSize.toInt()) {
                directoryReadFailures++
            }
            val nodeQueue = ArrayDeque<Int>()
            nodeQueue.add(0)
            val visited = HashSet<Int>()
            var nodesInDir = 0

            while (nodeQueue.isNotEmpty() && nodesInDir < MAX_WALK_NODES) {
                val wordOffset = nodeQueue.removeFirst()
                val byteOffset = wordOffset * 4
                if (byteOffset < 0 || byteOffset + 14 > dirBytes.size || !visited.add(wordOffset)) {
                    continue
                }
                nodesInDir++

                val bb = ByteBuffer.wrap(dirBytes, byteOffset, dirBytes.size - byteOffset)
                    .order(ByteOrder.LITTLE_ENDIAN)
                val left = bb.short.toInt() and 0xFFFF
                val right = bb.short.toInt() and 0xFFFF
                if (left == 0xFFFF && right == 0xFFFF) continue

                val entrySector = bb.int.toLong() and 0xFFFFFFFFL
                val entrySize = bb.int.toLong() and 0xFFFFFFFFL
                val attrs = bb.get().toInt() and 0xFF
                val nameLen = bb.get().toInt() and 0xFF

                if (byteOffset + 14 + nameLen > dirBytes.size) continue
                val entryName = String(dirBytes, byteOffset + 14, nameLen, Charsets.ISO_8859_1)
                val isDir = (attrs and 0x10) != 0
                val fullPath = if (prefix.isEmpty()) entryName else "$prefix/$entryName"

                val entryEnd = (entrySector * SECTOR_SIZE) + entrySize
                if (entryEnd > (fileSize - gameOffset)) {
                    truncatedEntries++
                } else if (entryEnd > maxEndOffset) {
                    maxEndOffset = entryEnd
                }

                if (samples.size < MAX_SAMPLE_ENTRIES) {
                    samples.add(
                        XdvdfsEntryInfo(
                            path = fullPath,
                            sector = entrySector,
                            size = entrySize,
                            isDirectory = isDir,
                        )
                    )
                }

                if (isDir) {
                    dirCount++
                    if (entrySize in 1L..(8L * 1024L * 1024L)) {
                        queue.add(Triple(entrySector, entrySize, fullPath))
                    }
                } else {
                    fileCount++
                    val lower = fullPath.lowercase(Locale.US)
                    if (lower == "default.xex" || (xexSector < 0L && lower.endsWith("/default.xex"))) {
                        xexSector = entrySector
                        xexSize = entrySize
                    } else if (lower == "default.xbe") {
                        hasXbe = true
                    }
                }

                if (left != 0 && left != 0xFFFF) nodeQueue.add(left)
                if (right != 0 && right != 0xFFFF) nodeQueue.add(right)
            }
        }

        val xexInfo = if (xexSector >= 0L && xexSize >= 24L) {
            parseXexExecutionInfo(channel, gameOffset + (xexSector * SECTOR_SIZE), fileSize)
        } else {
            null
        }

        val titleId = xexInfo?.titleId ?: deriveFallbackId(fileName)
        val mediaId = xexInfo?.mediaId ?: deriveFallbackId(fileName + "_MID")
        val note = buildString {
            append("Detected ${detected.label} volume at 0x${gameOffset.toString(16).uppercase(Locale.US)}. ")
            if (xexInfo != null) {
                append("Parsed XEX2 Execution Info from default.xex.")
            } else if (hasXbe) {
                append("Found original Xbox default.xbe.")
            } else {
                append("XDVDFS tree parsed; default.xex not located so fallback IDs assigned.")
            }
            if (truncatedEntries > 0 || directoryReadFailures > 0) {
                append(" Warning: ")
                if (truncatedEntries > 0) append("$truncatedEntries truncated entry(ies)")
                if (truncatedEntries > 0 && directoryReadFailures > 0) append(", ")
                if (directoryReadFailures > 0) append("$directoryReadFailures incomplete directory read(s)")
                append(".")
            }
        }

        return IsoMetadata(
            sourceUri = sourceUri,
            fileName = fileName,
            fileSize = fileSize,
            formatType = detected,
            isValidXboxMedia = true,
            gamePartitionOffset = gameOffset,
            rootDirSector = rootDirSector,
            rootDirSize = rootDirSize,
            usedDataEndOffset = maxEndOffset.coerceAtLeast(SECTOR_SIZE),
            totalFiles = fileCount,
            totalDirectories = dirCount,
            hasDefaultXex = xexSector >= 0L,
            hasDefaultXbe = hasXbe,
            titleName = fallbackTitle,
            titleId = titleId,
            mediaId = mediaId,
            versionHex = xexInfo?.versionHex ?: "00000001",
            baseVersionHex = xexInfo?.baseVersionHex ?: "00000001",
            platform = xexInfo?.platform ?: 0,
            executableType = xexInfo?.executableType ?: 0,
            discNumber = xexInfo?.discNumber ?: 1,
            discCount = xexInfo?.discCount ?: 1,
            savegameId = xexInfo?.savegameId ?: titleId,
            sampleEntries = samples,
            diagnosticNote = note,
            truncatedEntryCount = truncatedEntries,
            directoryReadFailures = directoryReadFailures,
        )
    }

    private data class XexExecutionInfo(
        val mediaId: String,
        val versionHex: String,
        val baseVersionHex: String,
        val titleId: String,
        val platform: Int,
        val executableType: Int,
        val discNumber: Int,
        val discCount: Int,
        val savegameId: String,
    )

    private fun parseXexExecutionInfo(
        channel: FileChannel,
        xexOffset: Long,
        fileSize: Long,
    ): XexExecutionInfo? {
        if (xexOffset + 24L > fileSize) return null
        val headerBytes = readBytes(channel, xexOffset, 24)
        if (!headerBytes.copyOfRange(0, 4).contentEquals(XEX2_MAGIC)) return null

        val bb = ByteBuffer.wrap(headerBytes).order(ByteOrder.BIG_ENDIAN)
        bb.position(20)
        val optionalHeaderCount = bb.int
        if (optionalHeaderCount <= 0 || optionalHeaderCount > 256) return null

        val tableSize = optionalHeaderCount * 8
        if (xexOffset + 24L + tableSize > fileSize) return null
        val tableBytes = readBytes(channel, xexOffset + 24L, tableSize)
        val tb = ByteBuffer.wrap(tableBytes).order(ByteOrder.BIG_ENDIAN)

        for (i in 0 until optionalHeaderCount) {
            val key = tb.int
            val valueOffset = tb.int.toLong() and 0xFFFFFFFFL
            if (key == OPT_HEADER_EXECUTION_INFO) {
                val infoPos = xexOffset + valueOffset
                if (infoPos + 24L > fileSize) return null
                val infoBytes = readBytes(channel, infoPos, 24)
                return XexExecutionInfo(
                    mediaId = infoBytes.copyOfRange(0, 4).toHexUpper(),
                    versionHex = infoBytes.copyOfRange(4, 8).toHexUpper(),
                    baseVersionHex = infoBytes.copyOfRange(8, 12).toHexUpper(),
                    titleId = infoBytes.copyOfRange(12, 16).toHexUpper(),
                    platform = infoBytes[16].toInt() and 0xFF,
                    executableType = infoBytes[17].toInt() and 0xFF,
                    discNumber = (infoBytes[18].toInt() and 0xFF).coerceAtLeast(1),
                    discCount = (infoBytes[19].toInt() and 0xFF).coerceAtLeast(1),
                    savegameId = infoBytes.copyOfRange(20, 24).toHexUpper(),
                )
            }
        }
        return null
    }

    private fun readBytes(channel: FileChannel, offset: Long, length: Int): ByteArray {
        val safeLen = length.coerceAtLeast(0)
        val buffer = ByteBuffer.allocate(safeLen)
        channel.position(offset)
        var total = 0
        while (total < safeLen) {
            val read = channel.read(buffer)
            if (read <= 0) break
            total += read
        }
        return if (total < safeLen) buffer.array().copyOf(total) else buffer.array()
    }

    private fun queryDisplayNameAndSize(uri: Uri): Pair<String, Long> {
        if (uri.scheme == "file") {
            val file = uri.path?.let { java.io.File(it) }
            if (file != null) {
                return file.name to file.length()
            }
        }
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "game.iso"
        var size = 0L
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                    name = cursor.getString(nameIdx)
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }

    private fun deriveFallbackId(seed: String): String {
        val hash = MessageDigest.getInstance("SHA-1").digest(seed.toByteArray(Charsets.UTF_8))
        return hash.copyOfRange(0, 4).toHexUpper()
    }
}
