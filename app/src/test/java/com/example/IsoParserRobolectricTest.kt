package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.DiagnosticIsoGenerator
import com.example.core.IsoFormatType
import com.example.core.PaddingMode
import com.example.core.XgdIsoParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IsoParserRobolectricTest {

    @Test
    fun `diagnostic ISO parses XDVDFS tree and XEX2 execution info accurately`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val uri = DiagnosticIsoGenerator.generateTestIso(context)
        val parser = XgdIsoParser(context)
        val meta = parser.parseUri(uri)

        assertTrue("Expected valid Xbox media volume", meta.isValidXboxMedia)
        assertEquals(IsoFormatType.XSF, meta.formatType)
        assertTrue("Expected default.xex to be found", meta.hasDefaultXex)
        assertEquals("58410F1B", meta.titleId)
        assertEquals("2A8F44C1", meta.mediaId)
        assertEquals(1, meta.discNumber)
        assertEquals(1, meta.discCount)
        assertEquals(2, meta.totalFiles)

        val fullEst = meta.estimateGod(PaddingMode.FULL)
        val noneEst = meta.estimateGod(PaddingMode.NONE)
        assertTrue("Expected FULL trim to be smaller than NONE", fullEst.totalGodBytes < noneEst.totalGodBytes)
        assertEquals(1, fullEst.partCount)
    }
}
