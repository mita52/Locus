package com.example

import com.example.data.FileOpener
import java.io.File
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileProviderSecurityTest {

  @get:Rule
  val tempFolder = TemporaryFolder()

  private fun resolveProjectFile(relativePath: String): File {
    val direct = File(relativePath)
    if (direct.exists()) return direct
    val fromApp = File("..", relativePath)
    if (fromApp.exists()) return fromApp
    error("Could not locate $relativePath from ${File(".").absolutePath}")
  }

  @Test
  fun `file_paths xml removes root-path and private app storage paths`() {
    val xmlFile = resolveProjectFile("app/src/main/res/xml/file_paths.xml")
    val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlFile)
    val pathsNode = doc.documentElement
    assertEquals("paths", pathsNode.tagName)

    val entries = mutableListOf<Triple<String, String, String>>()
    val children = pathsNode.childNodes
    for (i in 0 until children.length) {
      val node = children.item(i)
      if (node.nodeType == org.w3c.dom.Node.ELEMENT_NODE) {
        val el = node as org.w3c.dom.Element
        entries.add(Triple(el.tagName, el.getAttribute("name"), el.getAttribute("path")))
      }
    }

    assertFalse("root-path must be removed", entries.any { it.first == "root-path" })
    assertFalse("files-path must be removed", entries.any { it.first == "files-path" })
    assertFalse("external-files-path must be removed", entries.any { it.first == "external-files-path" })
    assertFalse("root cache-path '.' must not be used", entries.any { it.first == "cache-path" && it.third == "." })

    assertEquals(
      listOf(
        Triple("external-path", "external_files", "."),
        Triple("cache-path", "external_volume_share", "shared_external/"),
      ),
      entries,
    )
  }

  @Test
  fun `manifest FileProvider is non-exported and requires explicit URI permission grants`() {
    val manifestFile = resolveProjectFile("app/src/main/AndroidManifest.xml")
    val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifestFile)
    val providers = doc.getElementsByTagName("provider")
    assertEquals(1, providers.length)

    val provider = providers.item(0) as org.w3c.dom.Element
    assertEquals("androidx.core.content.FileProvider", provider.getAttribute("android:name"))
    assertEquals("\${applicationId}.fileprovider", provider.getAttribute("android:authorities"))
    assertEquals("false", provider.getAttribute("android:exported"))
    assertEquals("true", provider.getAttribute("android:grantUriPermissions"))
  }

  @Test
  fun `isSameOrDescendant prevents prefix bypass across sibling directories`() {
    val privateRoot = tempFolder.newFolder("app_data", "com.locus")
    val siblingDir = tempFolder.newFolder("app_data", "com.locus_extra")
    val insidePrivate = File(privateRoot, "locus_trash_index.json").apply { writeText("[]") }
    val insideSibling = File(siblingDir, "public.txt").apply { writeText("ok") }

    assertTrue(FileOpener.isSameOrDescendant(privateRoot, privateRoot))
    assertTrue(FileOpener.isSameOrDescendant(insidePrivate, privateRoot))
    assertFalse(FileOpener.isSameOrDescendant(insideSibling, privateRoot))
  }

  @Test
  fun `isAllowedLocalFile rejects private roots trash folders directories and escaping symlinks`() {
    val root = tempFolder.newFolder("sim_device")
    val externalShared = File(root, "storage/emulated/0").apply { mkdirs() }
    val privateFiles = File(root, "data/user/0/com.locus/files").apply { mkdirs() }
    val privateCache = File(root, "data/user/0/com.locus/cache").apply { mkdirs() }
    val externalPrivate = File(externalShared, "Android/data/com.locus").apply { mkdirs() }
    val forbiddenRoots = listOf(privateFiles, privateCache, externalPrivate).map { it.canonicalFile }

    // Legitimate shared user file -> allowed
    val sharedDoc = File(externalShared, "Documents/report.pdf").apply {
      parentFile?.mkdirs()
      writeText("%PDF")
    }
    assertTrue(FileOpener.isAllowedLocalFile(sharedDoc.canonicalFile, forbiddenRoots))

    // Directory -> rejected
    assertFalse(FileOpener.isAllowedLocalFile(sharedDoc.parentFile!!.canonicalFile, forbiddenRoots))

    // Internal filesDir / cacheDir / Android/data -> rejected
    val indexFile = File(privateFiles, "locus_trash_index.json").apply { writeText("[]") }
    val cachedFile = File(privateCache, "shared_external/secret.txt").apply {
      parentFile?.mkdirs()
      writeText("secret")
    }
    val appPrivateExt = File(externalPrivate, "files/private.txt").apply {
      parentFile?.mkdirs()
      writeText("private")
    }
    assertFalse(FileOpener.isAllowedLocalFile(indexFile.canonicalFile, forbiddenRoots))
    assertFalse(FileOpener.isAllowedLocalFile(cachedFile.canonicalFile, forbiddenRoots))
    assertFalse(FileOpener.isAllowedLocalFile(appPrivateExt.canonicalFile, forbiddenRoots))

    // Any locus_trash directory anywhere -> rejected
    val trashFile = File(externalShared, "locus_trash/deleted.txt").apply {
      parentFile?.mkdirs()
      writeText("trashed")
    }
    assertFalse(FileOpener.isAllowedLocalFile(trashFile.canonicalFile, forbiddenRoots))

    // Traversal into private filesDir -> rejected
    val traversalFile = File("${externalShared.absolutePath}/../../../data/user/0/com.locus/files/locus_trash_index.json")
    assertFalse(FileOpener.isAllowedLocalFile(traversalFile.canonicalFile, forbiddenRoots))

    // Symlink inside shared storage pointing to private filesDir -> rejected via canonicalization
    val symlinkTarget = File(externalShared, "Documents/escape_link.json").toPath()
    runCatching { Files.createSymbolicLink(symlinkTarget, indexFile.toPath()) }.onSuccess {
      assertFalse(FileOpener.isAllowedLocalFile(symlinkTarget.toFile().canonicalFile, forbiddenRoots))
    }
  }

  @Test
  fun `sanitizeStagedFileName prevents traversal and null bytes`() {
    assertEquals(".._.._etc_passwd".trimStart('.'), FileOpener.sanitizeStagedFileName("../../etc/passwd"))
    assertEquals("_.._secret.txt", FileOpener.sanitizeStagedFileName("/../secret.txt"))
    assertEquals("shared_file", FileOpener.sanitizeStagedFileName("..."))
    assertEquals("photo_1.jpg", FileOpener.sanitizeStagedFileName("photo_1.jpg"))
  }
}
