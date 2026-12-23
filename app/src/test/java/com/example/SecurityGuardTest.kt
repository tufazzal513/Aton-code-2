package com.example

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the Phase B security baseline for backup rules:
 *
 *  - API <= 30 uses `res/xml/backup_rules.xml` (fullBackupContent).
 *  - API 31+ uses `res/xml/data_extraction_rules.xml` (cloud backup + device transfer).
 *
 * The original files shipped as untouched Android Studio sample templates
 * (every rule commented out), so Auto Backup would have uploaded the encrypted
 * API-key vault SharedPreferences, the Room database and the DataStore file.
 * The rules must stay explicit: every domain excluded, and the manifest must
 * keep pointing at both files.
 */
class SecurityGuardTest {

    private val comment = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val excludedDomains = listOf("sharedpref", "database", "file", "root", "external")

    private val mainCandidates = listOf("src/main", "app/src/main")

    private fun readMain(relativePath: String): String {
        val candidates = mainCandidates.map { File(it, relativePath) }
        val file = candidates.firstOrNull { it.isFile }
            ?: error(
                "Cannot locate " + relativePath + " from " + File(".").absolutePath +
                    "; the guard would silently pass, so this is a failure."
            )
        return file.readText()
    }

    private fun withoutComments(xml: String): String = comment.replace(xml, "")

    private fun assertExcludes(xml: String, label: String) {
        val body = withoutComments(xml)
        assertFalse(
            label + " must not <include> anything (all domains are excluded)",
            body.contains("<include")
        )
        for (domain in excludedDomains) {
            assertTrue(
                label + " must exclude domain=\"" + domain + "\"",
                body.contains("<exclude domain=\"" + domain + "\"")
            )
        }
    }

    @Test
    fun `backup rules exclude every domain and are not the sample template`() {
        val xml = readMain("res/xml/backup_rules.xml")
        assertExcludes(xml, "backup_rules.xml")
        val body = withoutComments(xml)
        assertTrue("full-backup-content root element", body.contains("<full-backup-content>"))
        assertTrue(
            "The encrypted vault SharedPreferences must be covered by the sharedpref exclusion",
            body.contains("domain=\"sharedpref\"")
        )
    }

    @Test
    fun `data extraction rules exclude every domain for cloud backup and device transfer`() {
        val body = withoutComments(readMain("res/xml/data_extraction_rules.xml"))
        val cloudStart = body.indexOf("<cloud-backup>")
        val cloudEnd = body.indexOf("</cloud-backup>")
        val transferStart = body.indexOf("<device-transfer>")
        val transferEnd = body.indexOf("</device-transfer>")
        assertTrue("cloud-backup block must exist and be active", cloudStart >= 0 && cloudEnd > cloudStart)
        assertTrue(
            "device-transfer block must exist and be active",
            transferStart >= 0 && transferEnd > transferStart
        )
        assertExcludes(body.substring(cloudStart, cloudEnd), "cloud-backup")
        assertExcludes(body.substring(transferStart, transferEnd), "device-transfer")
    }

    @Test
    fun `manifest keeps backup wiring and does not opt out silently`() {
        val manifest = withoutComments(readMain("AndroidManifest.xml"))
        assertTrue(
            "Manifest must reference @xml/backup_rules",
            manifest.contains("android:fullBackupContent=\"@xml/backup_rules\"")
        )
        assertTrue(
            "Manifest must reference @xml/data_extraction_rules",
            manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\"")
        )
        assertTrue(
            "allowBackup must stay declared explicitly",
            manifest.contains("android:allowBackup=")
        )
    }
}
