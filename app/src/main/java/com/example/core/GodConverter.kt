package com.example.core

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.core.Formatters.toHexUpper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.FileInputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale

data class ConversionResult(
    val status: ConversionStatus,
    val outputGodBytes: Long,
    val partCount: Int,
    val hashedBlocks: Long,
    val rootHashHex: String,
    val durationMs: Long,
    val averageSpeedBytesPerSec: Long,
    val outputPathSummary: String,
    val errorMessage: String = "",
    val integrityWarnings: List<String> = emptyList(),
)

class GodConverter(private val context: Context) {

    companion object {
        private const val BLOCK_SIZE = IsoMetadata.SVOD_BLOCK_SIZE // 0x1000
        private const val BLOCKS_PER_L0 = IsoMetadata.BLOCKS_PER_L0 // 0xCC (204)
        private const val L0_PER_L1 = IsoMetadata.L0_PER_L1 // 0xCB (203)
        private const val GOD_HEADER_SIZE = IsoMetadata.GOD_HEADER_SIZE // 0xB000
        private const val SHA1_SIZE = 20
        private const val IO_BUFFER_SIZE = 1024 * 1024
        private val LIVE_MAGIC = byteArrayOf('L'.code.toByte(), 'I'.code.toByte(), 'V'.code.toByte(), 'E'.code.toByte())
    }

    suspend fun convert(
        jobId: String,
        metadata: IsoMetadata,
        paddingMode: PaddingMode,
        outputTreeUri: Uri,
        createTitleFolder: Boolean,
        verifySha1: Boolean,
        onProgress: (ConversionProgress) -> Unit,
    ): ConversionResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val logs = ArrayDeque<String>()
        fun addLog(msg: String) {
            if (logs.size >= 80) logs.removeFirst()
            logs.addLast(msg)
        }

        val estimate = metadata.estimateGod(paddingMode)
        val totalPayload = estimate.payloadBytes
        val totalParts = estimate.partCount
        val containerName = metadata.godContainerName()
        val cleanTitleId = metadata.titleId.filter { it.isLetterOrDigit() }.uppercase(Locale.US).padStart(8, '0').take(8)
        val pathSummary = if (createTitleFolder) {
            "$cleanTitleId/00007000/$containerName"
        } else {
            "$containerName"
        }

        addLog("Init GOD job: ${metadata.titleName} [$cleanTitleId]")
        addLog("Format: ${metadata.formatType.label} • Trim: ${paddingMode.label} • Est. $totalParts part(s)")

        onProgress(
            ConversionProgress(
                jobId = jobId,
                titleName = metadata.titleName,
                status = ConversionStatus.CONVERTING,
                bytesProcessed = 0L,
                totalBytes = totalPayload,
                currentPart = 1,
                totalParts = totalParts,
                outputSummary = pathSummary,
                logs = logs.toList(),
            )
        )

        var bytesProcessed = 0L
        var hashedBlocks = 0L
        var lastEmitTime = startTime
        var rootHash = ByteArray(SHA1_SIZE)
        var actualGodDataBytes = 0L
        var partsWritten = 0
        val integrityWarnings = mutableListOf<String>()
        var shortReadLogged = false

        try {
            val rootDocId = DocumentsContract.getTreeDocumentId(outputTreeUri)
            val rootDirUri = DocumentsContract.buildDocumentUriUsingTree(outputTreeUri, rootDocId)

            val containerParentUri = if (createTitleFolder) {
                val titleDir = ensureDirectory(outputTreeUri, rootDirUri, cleanTitleId)
                ensureDirectory(outputTreeUri, titleDir, "00007000")
            } else {
                rootDirUri
            }

            val dataDirUri = ensureDirectory(outputTreeUri, containerParentUri, "$containerName.data")
            addLog("Target folder ready: $pathSummary.data/")

            val sourceUri = Uri.parse(metadata.sourceUri)
            val sha1 = MessageDigest.getInstance("SHA-1")
            val l0Buffer = ByteArray(BLOCK_SIZE)
            val l1Buffer = ByteArray(BLOCK_SIZE)
            val zeroBlock = ByteArray(BLOCK_SIZE)
            val dataSlotBuffers = Array(BLOCKS_PER_L0) { ByteArray(BLOCK_SIZE) }
            val cachedL0Blocks = ArrayList<Pair<ByteArray, Array<ByteArray>>>(L0_PER_L1)

            val partHashes = mutableListOf<ByteArray>()

            context.contentResolver.openFileDescriptor(sourceUri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                    val startOffset = metadata.gamePartitionOffset.coerceIn(0L, metadata.fileSize)
                    channel.position(startOffset)

                    var remaining = totalPayload
                    var partIndex = 0
                    val readChunk = ByteBuffer.allocate(BLOCK_SIZE)

                    while (remaining > 0L) {
                        currentCoroutineContext().ensureActive()
                        val partName = String.format(Locale.US, "Data%04d", partIndex)
                        val partUri = createOrReplaceFile(
                            treeUri = outputTreeUri,
                            parentUri = dataDirUri,
                            displayName = partName,
                        )
                        addLog("Writing $partName (${partIndex + 1}/$totalParts)...")

                        l1Buffer.fill(0)
                        cachedL0Blocks.clear()
                        var l0CountInPart = 0

                        context.contentResolver.openOutputStream(partUri, "wt")?.use { rawOut ->
                            BufferedOutputStream(rawOut, IO_BUFFER_SIZE).use { out ->
                                // Reserve L1 hash table slot at byte 0; write zeros first if streaming,
                                // or compute block-by-block for real SVOD layout.
                                // Since each L1 table in a part file is <= 170MB, we compute L1 per part
                                // by writing L1 placeholder then patching via "rw" if supported,
                                // otherwise buffering part hashes and writing verified final L1 table.
                                out.write(zeroBlock) // L1 table slot (0x1000 bytes)
                                actualGodDataBytes += BLOCK_SIZE

                                while (remaining > 0L && l0CountInPart < L0_PER_L1) {
                                    currentCoroutineContext().ensureActive()
                                    l0Buffer.fill(0)
                                    var blocksInThisL0 = 0

                                    while (remaining > 0L && blocksInThisL0 < BLOCKS_PER_L0) {
                                        val toRead = minOf(BLOCK_SIZE.toLong(), remaining).toInt()
                                        val slot = dataSlotBuffers[blocksInThisL0]

                                        readChunk.clear()
                                        readChunk.limit(toRead)
                                        var got = 0
                                        while (got < toRead) {
                                            val r = channel.read(readChunk)
                                            if (r <= 0) break
                                            got += r
                                        }
                                        readChunk.flip()
                                        readChunk.get(slot, 0, got)
                                        if (got < BLOCK_SIZE) {
                                            // Always clear trailing bytes to prevent stale data from previous blocks on short reads/EOF
                                            slot.fill(0, got, BLOCK_SIZE)
                                        }
                                        if (got < toRead && !shortReadLogged) {
                                            shortReadLogged = true
                                            val warn = "Source ISO reached EOF early ($got/$toRead bytes in block); remaining bytes zero-padded."
                                            integrityWarnings.add(warn)
                                            addLog("WARN: $warn")
                                        }

                                        if (verifySha1) {
                                            sha1.reset()
                                            sha1.update(slot, 0, BLOCK_SIZE)
                                            val digest = sha1.digest()
                                            System.arraycopy(digest, 0, l0Buffer, blocksInThisL0 * SHA1_SIZE, SHA1_SIZE)
                                            hashedBlocks++
                                        }

                                        blocksInThisL0++
                                        remaining -= toRead
                                        bytesProcessed += toRead
                                    }

                                    if (verifySha1) {
                                        sha1.reset()
                                        sha1.update(l0Buffer, 0, BLOCK_SIZE)
                                        val l0Digest = sha1.digest()
                                        System.arraycopy(l0Digest, 0, l1Buffer, l0CountInPart * SHA1_SIZE, SHA1_SIZE)
                                        hashedBlocks++
                                    }

                                    // Write L0 hash block followed by its data blocks (authentic SVOD order)
                                    out.write(l0Buffer)
                                    actualGodDataBytes += BLOCK_SIZE
                                    for (i in 0 until blocksInThisL0) {
                                        out.write(dataSlotBuffers[i])
                                        actualGodDataBytes += BLOCK_SIZE
                                    }

                                    l0CountInPart++

                                    val now = System.currentTimeMillis()
                                    if (now - lastEmitTime >= 100L || remaining == 0L) {
                                        lastEmitTime = now
                                        val elapsedSec = ((now - startTime).coerceAtLeast(1L)) / 1000.0
                                        val speed = (bytesProcessed / elapsedSec).toLong()
                                        val eta = if (speed > 0L) ((totalPayload - bytesProcessed) / speed).coerceAtLeast(0L) else 0L
                                        onProgress(
                                            ConversionProgress(
                                                jobId = jobId,
                                                titleName = metadata.titleName,
                                                status = ConversionStatus.CONVERTING,
                                                bytesProcessed = bytesProcessed,
                                                totalBytes = totalPayload,
                                                currentPart = (partIndex + 1).coerceAtMost(totalParts),
                                                totalParts = totalParts,
                                                hashedBlocks = hashedBlocks,
                                                speedBytesPerSec = speed,
                                                etaSeconds = eta,
                                                outputSummary = pathSummary,
                                                logs = logs.toList(),
                                            )
                                        )
                                    }
                                }
                                out.flush()
                            }
                        } ?: error("Failed to open output stream for $partName")

                        // Patch the L1 hash table at offset 0 of the DataXXXX file
                        val patchError = patchL1Header(partUri, l1Buffer)
                        if (patchError != null && verifySha1) {
                            val warn = "Could not patch L1 hash table in $partName ($patchError). Provider may block random writes."
                            integrityWarnings.add(warn)
                            addLog("WARN: $warn")
                        }

                        sha1.reset()
                        sha1.update(l1Buffer, 0, BLOCK_SIZE)
                        val partRoot = sha1.digest()
                        partHashes.add(partRoot)
                        if (partIndex == 0) {
                            rootHash = partRoot
                        }
                        if (patchError == null) {
                            addLog("Sealed $partName • L1 SHA-1: ${partRoot.toHexUpper().take(12)}…")
                        }

                        partIndex++
                        partsWritten = partIndex
                    }
                }
            } ?: error("Failed to open source ISO file descriptor")

            // Write the 0xB000-byte LIVE GOD Header container file
            val headerBytes = buildLiveGodHeader(
                metadata = metadata,
                dataFilesCount = partsWritten,
                combinedDataSize = actualGodDataBytes,
                masterHash = rootHash,
            )
            val headerUri = createOrReplaceFile(
                treeUri = outputTreeUri,
                parentUri = containerParentUri,
                displayName = containerName,
            )
            context.contentResolver.openOutputStream(headerUri, "wt")?.use { out: OutputStream ->
                out.write(headerBytes)
                out.flush()
            } ?: error("Failed to write LIVE GOD header file")

            val headerVerifyError = verifyWrittenLiveHeader(headerUri, GOD_HEADER_SIZE)
            if (headerVerifyError != null) {
                integrityWarnings.add(headerVerifyError)
                addLog("WARN: $headerVerifyError")
            } else {
                addLog("Verified LIVE header integrity (${Formatters.formatBytes(GOD_HEADER_SIZE.toLong())})")
            }

            val durationMs = (System.currentTimeMillis() - startTime).coerceAtLeast(1L)
            val avgSpeed = (bytesProcessed * 1000L) / durationMs
            val rootHashHex = rootHash.toHexUpper()
            if (integrityWarnings.isEmpty()) {
                addLog("Complete! Root SHA-1: ${rootHashHex.take(16)}… in ${Formatters.formatDurationMs(durationMs)}")
            } else {
                addLog("Complete with ${integrityWarnings.size} warning(s) • Root SHA-1: ${rootHashHex.take(16)}…")
            }

            val finalTotalBytes = actualGodDataBytes + GOD_HEADER_SIZE.toLong()
            onProgress(
                ConversionProgress(
                    jobId = jobId,
                    titleName = metadata.titleName,
                    status = ConversionStatus.COMPLETED,
                    bytesProcessed = totalPayload,
                    totalBytes = totalPayload,
                    currentPart = partsWritten,
                    totalParts = partsWritten,
                    hashedBlocks = hashedBlocks,
                    speedBytesPerSec = avgSpeed,
                    etaSeconds = 0L,
                    rootHashHex = rootHashHex,
                    outputSummary = pathSummary,
                    logs = logs.toList(),
                    integrityWarnings = integrityWarnings.toList(),
                )
            )

            ConversionResult(
                status = ConversionStatus.COMPLETED,
                outputGodBytes = finalTotalBytes,
                partCount = partsWritten,
                hashedBlocks = hashedBlocks,
                rootHashHex = rootHashHex,
                durationMs = durationMs,
                averageSpeedBytesPerSec = avgSpeed,
                outputPathSummary = pathSummary,
                integrityWarnings = integrityWarnings.toList(),
            )
        } catch (ce: kotlinx.coroutines.CancellationException) {
            val durationMs = (System.currentTimeMillis() - startTime).coerceAtLeast(1L)
            addLog("Conversion cancelled by user.")
            onProgress(
                ConversionProgress(
                    jobId = jobId,
                    titleName = metadata.titleName,
                    status = ConversionStatus.CANCELLED,
                    bytesProcessed = bytesProcessed,
                    totalBytes = totalPayload,
                    currentPart = partsWritten,
                    totalParts = totalParts,
                    hashedBlocks = hashedBlocks,
                    outputSummary = pathSummary,
                    logs = logs.toList(),
                )
            )
            ConversionResult(
                status = ConversionStatus.CANCELLED,
                outputGodBytes = actualGodDataBytes,
                partCount = partsWritten,
                hashedBlocks = hashedBlocks,
                rootHashHex = rootHash.toHexUpper(),
                durationMs = durationMs,
                averageSpeedBytesPerSec = (bytesProcessed * 1000L) / durationMs,
                outputPathSummary = pathSummary,
                errorMessage = "Cancelled by user",
            )
        } catch (e: Exception) {
            val durationMs = (System.currentTimeMillis() - startTime).coerceAtLeast(1L)
            val err = e.message ?: "Unexpected I/O error during GOD conversion"
            addLog("ERROR: $err")
            onProgress(
                ConversionProgress(
                    jobId = jobId,
                    titleName = metadata.titleName,
                    status = ConversionStatus.FAILED,
                    bytesProcessed = bytesProcessed,
                    totalBytes = totalPayload,
                    currentPart = partsWritten,
                    totalParts = totalParts,
                    hashedBlocks = hashedBlocks,
                    outputSummary = pathSummary,
                    errorMessage = err,
                    logs = logs.toList(),
                )
            )
            ConversionResult(
                status = ConversionStatus.FAILED,
                outputGodBytes = actualGodDataBytes,
                partCount = partsWritten,
                hashedBlocks = hashedBlocks,
                rootHashHex = rootHash.toHexUpper(),
                durationMs = durationMs,
                averageSpeedBytesPerSec = 0L,
                outputPathSummary = pathSummary,
                errorMessage = err,
            )
        }
    }

    private fun patchL1Header(partUri: Uri, l1Block: ByteArray): String? {
        return try {
            val pfd = context.contentResolver.openFileDescriptor(partUri, "rw")
                ?: return "openFileDescriptor(rw) returned null"
            pfd.use { descriptor ->
                java.io.FileOutputStream(descriptor.fileDescriptor).channel.use { outChannel ->
                    outChannel.position(0L)
                    val buf = ByteBuffer.wrap(l1Block)
                    while (buf.hasRemaining()) {
                        outChannel.write(buf)
                    }
                    outChannel.force(false)
                }
            }
            null
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        }
    }

    private fun verifyWrittenLiveHeader(headerUri: Uri, expectedSize: Int): String? {
        return try {
            val stream = context.contentResolver.openInputStream(headerUri)
                ?: return "Could not re-open LIVE header for verification."
            stream.use { input ->
                val magic = ByteArray(4)
                var readMagic = 0
                while (readMagic < 4) {
                    val r = input.read(magic, readMagic, 4 - readMagic)
                    if (r <= 0) break
                    readMagic += r
                }
                if (readMagic < 4 || !magic.contentEquals(LIVE_MAGIC)) {
                    return "LIVE header magic verification failed."
                }
                var totalRead = readMagic
                val buf = ByteArray(4096)
                while (true) {
                    val r = input.read(buf)
                    if (r <= 0) break
                    totalRead += r
                }
                if (totalRead != expectedSize) {
                    return "LIVE header size mismatch ($totalRead / $expectedSize bytes)."
                }
            }
            null
        } catch (e: Exception) {
            "LIVE header verification skipped: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun buildLiveGodHeader(
        metadata: IsoMetadata,
        dataFilesCount: Int,
        combinedDataSize: Long,
        masterHash: ByteArray,
    ): ByteArray {
        val header = ByteArray(GOD_HEADER_SIZE)
        val bb = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)

        // 0x000: Magic "LIVE"
        System.arraycopy(LIVE_MAGIC, 0, header, 0x000, 4)

        // 0x340: Header size / Metadata version (2) / Content Type (0x00007000 = Games on Demand)
        bb.position(0x340)
        bb.putInt(0x0000AD0E)
        bb.putInt(0x00007000) // Games on Demand
        bb.putInt(0x00000002) // Metadata Version 2
        bb.putLong(combinedDataSize)

        // 0x354: Execution Info (Media ID, Version, Base Version, Title ID, Platform, ExecType, Disc#, DiscCount, SavegameId)
        System.arraycopy(Formatters.hexToBytes(metadata.mediaId, 4), 0, header, 0x354, 4)
        System.arraycopy(Formatters.hexToBytes(metadata.versionHex, 4), 0, header, 0x358, 4)
        System.arraycopy(Formatters.hexToBytes(metadata.baseVersionHex, 4), 0, header, 0x35C, 4)
        System.arraycopy(Formatters.hexToBytes(metadata.titleId, 4), 0, header, 0x360, 4)
        header[0x364] = metadata.platform.toByte()
        header[0x365] = metadata.executableType.toByte()
        header[0x366] = metadata.discNumber.coerceIn(1, 255).toByte()
        header[0x367] = metadata.discCount.coerceIn(1, 255).toByte()
        System.arraycopy(Formatters.hexToBytes(metadata.savegameId, 4), 0, header, 0x368, 4)

        // 0x379: SVOD Volume Descriptor (24 bytes header descriptor)
        header[0x379] = 0x24
        header[0x37A] = 0x05
        header[0x37B] = 0x05
        header[0x37C] = 0x11
        System.arraycopy(masterHash.copyOf(SHA1_SIZE), 0, header, 0x37D, SHA1_SIZE)

        // 0x3A0: Data Files Count (UInt32 LE) & Combined Size (UInt64 LE)
        val le = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        le.position(0x3A0)
        le.putInt(dataFilesCount)
        le.putLong(combinedDataSize)

        // 0x411 & 0x1691: Title Name in UTF-16BE (max 128 bytes)
        val titleUtf16 = metadata.titleName.take(64).toByteArray(Charsets.UTF_16BE)
        System.arraycopy(titleUtf16, 0, header, 0x411, titleUtf16.size)
        System.arraycopy(titleUtf16, 0, header, 0x1691, titleUtf16.size)

        // 0xA000: Root SVOD Hash Table block
        System.arraycopy(masterHash.copyOf(SHA1_SIZE), 0, header, 0xA000, SHA1_SIZE)

        // Compute SHA-1 over the metadata body (0x344..0xA000) and place at 0x32C (header digest)
        val sha1 = MessageDigest.getInstance("SHA-1")
        sha1.update(header, 0x344, 0xA000 - 0x344)
        val headerHash = sha1.digest()
        System.arraycopy(headerHash, 0, header, 0x32C, SHA1_SIZE)

        return header
    }

    private fun ensureDirectory(treeUri: Uri, parentUri: Uri, dirName: String): Uri {
        val existing = findChildDocument(treeUri, parentUri, dirName, DocumentsContract.Document.MIME_TYPE_DIR)
        if (existing != null) return existing
        return DocumentsContract.createDocument(
            context.contentResolver,
            parentUri,
            DocumentsContract.Document.MIME_TYPE_DIR,
            dirName,
        ) ?: error("Could not create folder '$dirName' in output directory.")
    }

    private fun createOrReplaceFile(treeUri: Uri, parentUri: Uri, displayName: String): Uri {
        val existing = findChildDocument(treeUri, parentUri, displayName, null)
        if (existing != null) {
            try {
                DocumentsContract.deleteDocument(context.contentResolver, existing)
            } catch (_: Exception) {
                return existing
            }
        }
        return DocumentsContract.createDocument(
            context.contentResolver,
            parentUri,
            "application/octet-stream",
            displayName,
        ) ?: error("Could not create output file '$displayName'.")
    }

    private fun findChildDocument(
        treeUri: Uri,
        parentUri: Uri,
        targetName: String,
        requiredMime: String?,
    ): Uri? {
        val parentDocId = DocumentsContract.getDocumentId(parentUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        context.contentResolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val name = if (nameIdx >= 0) cursor.getString(nameIdx) else continue
                if (name.equals(targetName, ignoreCase = false)) {
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else ""
                    if (requiredMime == null || mime == requiredMime) {
                        val docId = cursor.getString(idIdx)
                        return DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    }
                }
            }
        }
        return null
    }
}
