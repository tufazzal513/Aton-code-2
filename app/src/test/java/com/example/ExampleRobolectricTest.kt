package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.atoncode.agent.R
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.security.SecureKeyStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("ATON CODE", appName)
    }

    @Test
    fun `path traversal is rejected by ProjectFileManager`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fm = ProjectFileManager(context)

        assertNull(fm.sanitizeRelativePath("../secret.txt"))
        assertNull(fm.sanitizeRelativePath("src/../../etc/passwd"))
        assertNull(fm.sanitizeRelativePath("/abs/path.kt"))
        assertEquals(listOf("src", "main", "App.kt"), fm.sanitizeRelativePath("src/main/App.kt"))
        assertEquals(emptyList<String>(), fm.sanitizeRelativePath(""))
    }

    @Test
    fun `api key masking hides secret core`() {
        val ks = SecureKeyStore()
        val masked = ks.maskKey("sk-ant-api03-1234567890abcdef")
        assertNotNull(masked)
        assertEquals("sk-a••••cdef", masked)
    }
}
