package com.example.core

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Generates a valid, minimal XDVDFS (XSF) + XEX2 diagnostic ISO image in app cache so users
 * can test real parsing, sector trimming, and GOD container generation end-to-end without
 * needing a multi-gigabyte console dump on hand.
 */
object DiagnosticIsoGenerator {

    private const val SECTOR_SIZE = 2048
    private const val TOTAL_SECTORS = 2048 // 4.0 MB ISO with trailing padding sectors

    suspend fun generateTestIso(context: Context): Uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "diagnostic_iso").apply { mkdirs() }
        val isoFile = File(dir, "Sample_Homebrew_Diagnostic.iso")

        val image = ByteArray(TOTAL_SECTORS * SECTOR_SIZE)

        // Sector 32: XDVDFS volume descriptor ("MICROSOFT*XBOX*MEDIA")
        val descOffset = 32 * SECTOR_SIZE
        val magic = "MICROSOFT*XBOX*MEDIA".toByteArray(Charsets.US_ASCII)
        System.arraycopy(magic, 0, image, descOffset, magic.size)
        val descBb = ByteBuffer.wrap(image, descOffset + 20, 8).order(ByteOrder.LITTLE_ENDIAN)
        descBb.putInt(33) // root directory sector = 33
        descBb.putInt(SECTOR_SIZE) // root directory size = 2048 bytes

        // Sector 33: XDVDFS root directory tree containing default.xex (sector 34) and data.bin (sector 40)
        val rootOffset = 33 * SECTOR_SIZE
        val name1 = "default.xex".toByteArray(Charsets.ISO_8859_1)
        val name2 = "readme.txt".toByteArray(Charsets.ISO_8859_1)

        // Node 0: default.xex (word offset 0), right child at byte offset 28 (word offset 7)
        val n0 = ByteBuffer.wrap(image, rootOffset, 32).order(ByteOrder.LITTLE_ENDIAN)
        n0.putShort(0) // left
        n0.putShort(7) // right -> byte offset 28
        n0.putInt(34) // sector 34
        n0.putInt(512) // size 512 bytes
        n0.put(0x20) // file attribute
        n0.put(name1.size.toByte())
        System.arraycopy(name1, 0, image, rootOffset + 14, name1.size)

        // Node 1: readme.txt (word offset 7 -> byte offset 28)
        val n1Offset = rootOffset + 28
        val n1 = ByteBuffer.wrap(image, n1Offset, 32).order(ByteOrder.LITTLE_ENDIAN)
        n1.putShort(0)
        n1.putShort(0)
        n1.putInt(120) // sector 120 (leaves rest of 4 MB as trimmable padding!)
        val readmeBytes = "ISO2GOD Android Diagnostic Test Volume\nValid XDVDFS + XEX2 header.\n".toByteArray(Charsets.UTF_8)
        n1.putInt(readmeBytes.size)
        n1.put(0x20)
        n1.put(name2.size.toByte())
        System.arraycopy(name2, 0, image, n1Offset + 14, name2.size)

        // Sector 34: Minimal valid XEX2 header with Execution Info (0x00040006)
        val xexOffset = 34 * SECTOR_SIZE
        val xexBb = ByteBuffer.wrap(image, xexOffset, 256).order(ByteOrder.BIG_ENDIAN)
        xexBb.put("XEX2".toByteArray(Charsets.US_ASCII))
        xexBb.putInt(0) // module flags
        xexBb.putInt(0x100) // pe data offset
        xexBb.putInt(0) // reserved
        xexBb.putInt(0) // security info offset
        xexBb.putInt(1) // optional header count = 1
        // Optional header table entry 0: Execution Info at offset 0x40
        xexBb.putInt(0x00040006)
        xexBb.putInt(0x40)
        // Execution Info payload at offset 0x40 relative to xexOffset
        xexBb.position(xexOffset + 0x40)
        xexBb.putInt(0x2A8F44C1) // Media ID
        xexBb.putInt(0x00010002) // Version
        xexBb.putInt(0x00010000) // Base Version
        xexBb.putInt(0x58410F1B) // Title ID (XBLA-style test ID)
        xexBb.put(0x00) // Platform
        xexBb.put(0x00) // Exec type
        xexBb.put(0x01) // Disc 1
        xexBb.put(0x01) // Of 1
        xexBb.putInt(0x58410F1B) // Savegame ID

        // Sector 120: readme.txt payload
        System.arraycopy(readmeBytes, 0, image, 120 * SECTOR_SIZE, readmeBytes.size)

        // Remaining sectors (~3.75 MB) stay zeroed to demonstrate Full vs Partial vs None trimming
        FileOutputStream(isoFile).use { out ->
            out.write(image)
            out.flush()
        }
        Uri.fromFile(isoFile)
    }
}
