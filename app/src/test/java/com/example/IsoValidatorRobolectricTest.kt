package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.DiagnosticIsoGenerator
import com.example.core.IsoFormatType
import com.example.core.IsoMetadata
import com.example.core.IsoValidator
import com.example.core.PaddingMode
import com.example.core.ValidationSeverity
import com.example.core.XgdIsoParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IsoValidatorRobolectricTest {

    @Test
    fun `diagnostic ISO passes validation when output folder and space are ready`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val uri = DiagnosticIsoGenerator.generateTestIso(context)
        val meta = XgdIsoParser(context).parseUri(uri)

        val report = IsoValidator.validate(
            metadata = meta,
            paddingMode = PaddingMode.FULL,
            outputTreeUri = "file:///tmp/output",
            verifySha1 = true,
            context = context,
            availableStorageOverrideBytes = 1024L * 1024L * 1024L,
        )

        assertTrue("Expected conversion to be allowed", report.canConvert)
        assertEquals(0, report.errorCount)
        assertEquals(0, report.warningCount)
        assertEquals(ValidationSeverity.PASS, report.overallSeverity)
    }

    @Test
    fun `metadata form strictly validates hex IDs and disc numbering`() {
        assertEquals("ABCDEF12", IsoValidator.sanitizeHexInput("abg-cd!ef1299"))
        assertTrue(IsoValidator.isValidHexId("58410F1B"))
        assertFalse(IsoValidator.isValidHexId("58410G1B"))
        assertFalse(IsoValidator.isValidHexId("1234"))

        val valid = IsoValidator.validateMetadataForm("Halo 3", "4D5307E6", "2A8F44C1", "1", "2")
        assertTrue(valid.isValid)

        val badTitle = IsoValidator.validateMetadataForm("   ", "4D5307E6", "2A8F44C1", "1", "1")
        assertNotNull(badTitle.titleNameError)

        val badHex = IsoValidator.validateMetadataForm("Halo 3", "4D53ZZZZ", "1234", "1", "1")
        assertNotNull(badHex.titleIdError)
        assertNotNull(badHex.mediaIdError)

        val badDisc = IsoValidator.validateMetadataForm("Halo 3", "4D5307E6", "2A8F44C1", "3", "2")
        assertNotNull(badDisc.discError)
    }

    @Test
    fun `truncated entries, read failures, raw images, and disabled SHA-1 produce warnings`() {
        val meta = IsoMetadata(
            sourceUri = "file:///tmp/sample.iso",
            fileName = "sample.iso",
            fileSize = 64L * 1024L * 1024L,
            formatType = IsoFormatType.XSF,
            isValidXboxMedia = true,
            gamePartitionOffset = 0L,
            usedDataEndOffset = 72L * 1024L * 1024L,
            hasDefaultXex = false,
            titleName = "Sample Game",
            titleId = "00000000",
            mediaId = "2A8F44C1",
            truncatedEntryCount = 3,
            directoryReadFailures = 1,
        )

        val report = IsoValidator.validate(
            metadata = meta,
            paddingMode = PaddingMode.FULL,
            outputTreeUri = "file:///tmp/out",
            verifySha1 = false,
            context = null,
            availableStorageOverrideBytes = 500L * 1024L * 1024L,
        )

        assertTrue(report.canConvert)
        assertEquals(ValidationSeverity.WARNING, report.overallSeverity)
        val codes = report.issues.map { it.code }.toSet()
        assertTrue(codes.contains("XDVDFS_EXCEEDS_EOF"))
        assertTrue(codes.contains("TRUNCATED_ENTRIES"))
        assertTrue(codes.contains("DIR_READ_FAILURES"))
        assertTrue(codes.contains("XEX_MISSING"))
        assertTrue(codes.contains("ZERO_ID_WARNING"))
        assertTrue(codes.contains("SHA1_DISABLED"))
    }

    @Test
    fun `zero size, invalid hex, missing output, and insufficient space block conversion`() {
        val broken = IsoMetadata(
            sourceUri = "file:///tmp/missing.iso",
            fileName = "missing.iso",
            fileSize = 0L,
            formatType = IsoFormatType.RAW,
            isValidXboxMedia = false,
            gamePartitionOffset = 0L,
            titleName = "Broken",
            titleId = "ZZZZ1234",
            mediaId = "BAD",
            discNumber = 2,
            discCount = 1,
        )

        val report = IsoValidator.validate(
            metadata = broken,
            paddingMode = PaddingMode.FULL,
            outputTreeUri = "",
            verifySha1 = true,
            context = null,
            availableStorageOverrideBytes = 1024L,
        )

        assertFalse(report.canConvert)
        assertEquals(ValidationSeverity.ERROR, report.overallSeverity)
        val codes = report.issues.filter { it.severity == ValidationSeverity.ERROR }.map { it.code }.toSet()
        assertTrue(codes.contains("SOURCE_EMPTY"))
        assertTrue(codes.contains("INVALID_TITLE_ID"))
        assertTrue(codes.contains("INVALID_DISC_NUMBER"))
        assertTrue(codes.contains("OUTPUT_MISSING"))
        assertTrue(codes.contains("INSUFFICIENT_SPACE"))
    }
}
