package com.example

import com.example.data.model.ActiveBackend
import com.example.data.model.AppSettings
import com.example.data.model.BackendMode
import com.example.data.model.ModelFormat
import com.example.data.model.ModelRecord
import com.example.ui.components.formatGb
import com.example.ui.components.formatMb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `only litertlm and gemini nano formats are marked supported`() {
        assertTrue(ModelFormat.LITERTLM.isSupported)
        assertTrue(ModelFormat.GEMINI_NANO.isSupported)
        assertFalse(ModelFormat.UNSUPPORTED_GGUF.isSupported)
        assertFalse(ModelFormat.UNSUPPORTED_SAFETENSORS.isSupported)
        assertFalse(ModelFormat.UNSUPPORTED_CHECKPOINT.isSupported)
        assertFalse(ModelFormat.UNSUPPORTED_TASK.isSupported)
        assertFalse(ModelFormat.UNKNOWN.isSupported)
        assertEquals("AICore", ActiveBackend.AICORE_NPU.label)
    }

    @Test
    fun `model record resolves format enum safely`() {
        val record = ModelRecord(
            id = "m1",
            displayName = "Gemma 4 E2B",
            fileName = "gemma-4-e2b-it-int4.litertlm",
            localPath = "/data/user/0/com.localmind.ai/files/models/gemma-4-e2b-it-int4.litertlm",
            sourceUri = "content://downloads/1",
            sizeBytes = 2_147_483_648L,
            formatName = ModelFormat.LITERTLM.name,
            supportsVision = true
        )
        assertEquals(ModelFormat.LITERTLM, record.format)
        assertEquals("2.0 GB", formatGb(record.sizeBytes))
        assertEquals("2.00 GB", formatMb(record.sizeBytes))
    }

    @Test
    fun `default settings prioritize privacy and auto acceleration`() {
        val defaults = AppSettings()
        assertEquals(BackendMode.AUTO, defaults.defaultBackendMode)
        assertEquals(ActiveBackend.NONE.label, "None")
        assertTrue(defaults.resourceMonitorEnabled)
    }
}
