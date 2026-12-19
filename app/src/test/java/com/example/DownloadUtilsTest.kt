package com.example

import com.example.downloads.DownloadController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DownloadUtilsTest {

    @Test
    fun `sanitizes path traversal and control characters in filenames`() {
        val sanitized = DownloadController.sanitizeFileName("../secret/photo\nname.jpg")
        assertFalse(sanitized.contains('/'))
        assertFalse(sanitized.contains('\\'))
        assertFalse(sanitized.contains(".."))
        assertFalse(sanitized.contains('\n'))
    }

    @Test
    fun `falls back when filename is blank`() {
        assertEquals("icloud_download", DownloadController.sanitizeFileName("   "))
        assertEquals("icloud_download", DownloadController.sanitizeFileName(null))
    }
}
