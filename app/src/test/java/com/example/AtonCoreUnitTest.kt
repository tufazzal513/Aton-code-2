package com.example

import com.atoncode.app.core.files.PathSanitizer
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.security.SecureKeyStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AtonCoreUnitTest {

    @Test
    fun `path sanitizer rejects traversal and absolute paths`() {
        assertNull(PathSanitizer.sanitizeRelativePath("../secret.txt"))
        assertNull(PathSanitizer.sanitizeRelativePath("src/../../etc/passwd"))
        assertNull(PathSanitizer.sanitizeRelativePath("/abs/path.kt"))
        assertNull(PathSanitizer.sanitizeRelativePath("foo\u0000bar"))
        assertEquals(listOf("src", "main", "App.kt"), PathSanitizer.sanitizeRelativePath("src/main/App.kt"))
        assertEquals(emptyList<String>(), PathSanitizer.sanitizeRelativePath(""))
        assertEquals(emptyList<String>(), PathSanitizer.sanitizeRelativePath("."))
    }

    @Test
    fun `api key masking hides secret core`() {
        val ks = SecureKeyStore()
        assertEquals("sk-a••••cdef", ks.maskKey("sk-ant-api03-1234567890abcdef"))
        assertEquals("••••••••", ks.maskKey("short"))
    }

    @Test
    fun `file size formatter formats bytes and kilobytes`() {
        assertEquals("512 B", ProjectFileManager.formatFileSize(512))
        assertEquals("2 KB", ProjectFileManager.formatFileSize(2048))
    }
}
