package com.lichader.hipdanext

import com.lichader.hipdanext.data.fonts.FontCatalogue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * TD-03: backups leave out the credentials, the session cookies and upload work files, on every
 * Android version, and the rules name the files the app really uses. They leave out the 字体库's
 * fonts too, which could fill a backup's 25 MB.
 */
class BackupRulesTest {

    private val expected = setOf(
        "sharedpref:encrypted_shared_prefs.xml",
        "sharedpref:encrypted_cookies.xml",
        "file:upload/",
    ) + FontCatalogue.fonts.map { "file:fonts/${it.file}" }

    /** The excludes under [parent] (all if null) in res/xml/[name], as "domain:path". */
    private fun excludes(name: String, parent: String? = null): Set<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/xml/$name"))
        val scope = if (parent == null) doc.documentElement else doc.getElementsByTagName(parent).item(0) as Element
        val nodes = scope.getElementsByTagName("exclude")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .map { it.getAttribute("domain") + ":" + it.getAttribute("path") }.toSet()
    }

    private fun source(path: String) = File("src/main/java/com/lichader/hipdanext/$path").readText()

    @Test
    fun everyAndroidVersionLeavesOutTheSameFiles() {
        assertEquals(expected, excludes("backup_config.xml"))
        assertEquals(expected, excludes("data_extraction_rules.xml", "cloud-backup"))
        assertEquals(expected, excludes("data_extraction_rules.xml", "device-transfer"))
    }

    @Test
    fun theRulesNameTheFilesTheAppUses() {
        assertTrue(File("src/main/kotlin/com/lichader/hipdanext/bean/AccountCredentials.kt").readText()
            .contains("\"encrypted_shared_prefs\""))
        assertTrue(File("src/main/kotlin/com/lichader/hipdanext/okhttp/PersistentCookieStore.kt").readText()
            .contains("FILE = \"encrypted_cookies\""))
        assertTrue(File("src/main/kotlin/com/lichader/hipdanext/utils/Utils.kt").readText().contains("getFilesSubDir(\"upload\")"))
        assertTrue(File("src/main/kotlin/com/lichader/hipdanext/utils/Utils.kt").readText().contains("getFilesSubDir(\"fonts\")"))
    }

    @Test
    fun theManifestUsesBothRuleFiles() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:fullBackupContent=\"@xml/backup_config\""))
        assertTrue(manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""))
    }
}
