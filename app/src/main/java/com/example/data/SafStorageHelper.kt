package com.example.data

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.ExifInterface
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.webkit.MimeTypeMap
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale

internal class SafStorageHelper(private val context: Context) {

  private val resolver: ContentResolver
    get() = context.contentResolver

  fun persistTreePermission(treeUri: Uri): StorageRoot {
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    try {
      resolver.takePersistableUriPermission(treeUri, flags)
    } catch (_: SecurityException) {
      resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return buildSafRoot(treeUri)
      ?: throw IllegalStateException("選択されたストレージを読み取れませんでした")
  }

  fun releaseTreePermission(treeUriString: String) {
    val uri = Uri.parse(treeUriString)
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    runCatching { resolver.releasePersistableUriPermission(uri, flags) }
  }

  fun listPersistedSafRoots(): List<StorageRoot> {
    val persisted = resolver.persistedUriPermissions
    return persisted.mapNotNull { perm ->
      if (!perm.isReadPermission) return@mapNotNull null
      runCatching { buildSafRoot(perm.uri) }.getOrNull()
    }
  }

  private fun buildSafRoot(treeUri: Uri): StorageRoot? {
    val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
      ?: return null
    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)

    var displayName: String? = null
    resolver
      .query(docUri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)
      ?.use { cursor ->
        if (cursor.moveToFirst()) {
          val idx = cursor.getColumnIndex(Document.COLUMN_DISPLAY_NAME)
          if (idx >= 0 && !cursor.isNull(idx)) {
            displayName = cursor.getString(idx)
          }
        }
      }

    // Verify we can actually list or query this tree
    val capacityInfo = queryProviderCapacity(treeUri, treeDocId)
    val resolvedDisplayName = displayName
    val label =
      when {
        !capacityInfo.title.isNullOrBlank() && !resolvedDisplayName.isNullOrBlank() &&
          capacityInfo.title != resolvedDisplayName -> "${capacityInfo.title} ($resolvedDisplayName)"
        !resolvedDisplayName.isNullOrBlank() -> resolvedDisplayName
        !capacityInfo.title.isNullOrBlank() -> capacityInfo.title
        else -> treeUri.lastPathSegment ?: "外部ストレージ"
      }

    return StorageRoot(
      path = docUri.toString(),
      displayName = label,
      kind = StorageKind.SAF_TREE,
      totalBytes = capacityInfo.totalBytes,
      availableBytes = capacityInfo.availableBytes,
      isSaf = true,
      treeUriString = treeUri.toString(),
      rootDocumentId = treeDocId,
      accessNote =
        if (!hasWritePermission(treeUri)) {
          "読み取り専用で接続されています"
        } else {
          null
        },
    )
  }

  private fun hasWritePermission(treeUri: Uri): Boolean {
    return resolver.persistedUriPermissions.any {
      it.uri == treeUri && it.isWritePermission
    }
  }

  fun canWriteDocument(item: StorageItem): Boolean {
    if (!item.isSaf) return false
    val treeUri = item.safTreeUri?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return false
    if (!hasWritePermission(treeUri)) return false
    val docUri = runCatching { Uri.parse(item.path) }.getOrNull() ?: return false
    return runCatching {
      resolver.query(docUri, arrayOf(Document.COLUMN_FLAGS), null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) return@use false
        val idx = cursor.getColumnIndex(Document.COLUMN_FLAGS)
        if (idx >= 0 && !cursor.isNull(idx)) {
          (cursor.getInt(idx) and Document.FLAG_SUPPORTS_WRITE) != 0
        } else {
          true
        }
      } ?: false
    }.getOrDefault(false)
  }

  private data class SafCapacityInfo(
    val title: String? = null,
    val totalBytes: Long? = null,
    val availableBytes: Long? = null,
  )

  private fun queryProviderCapacity(treeUri: Uri, treeDocId: String): SafCapacityInfo {
    val authority = treeUri.authority ?: return SafCapacityInfo()
    val rootsUri = DocumentsContract.buildRootsUri(authority)
    return runCatching {
      resolver
        .query(
          rootsUri,
          arrayOf(
            Root.COLUMN_TITLE,
            Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_CAPACITY_BYTES,
            Root.COLUMN_AVAILABLE_BYTES,
          ),
          null,
          null,
          null,
        )
        ?.use { cursor ->
          val titleIdx = cursor.getColumnIndex(Root.COLUMN_TITLE)
          val docIdIdx = cursor.getColumnIndex(Root.COLUMN_DOCUMENT_ID)
          val capIdx = cursor.getColumnIndex(Root.COLUMN_CAPACITY_BYTES)
          val availIdx = cursor.getColumnIndex(Root.COLUMN_AVAILABLE_BYTES)

          var fallback: SafCapacityInfo? = null
          while (cursor.moveToNext()) {
            val rootDocId = if (docIdIdx >= 0 && !cursor.isNull(docIdIdx)) cursor.getString(docIdIdx) else null
            val title = if (titleIdx >= 0 && !cursor.isNull(titleIdx)) cursor.getString(titleIdx) else null
            val total = if (capIdx >= 0 && !cursor.isNull(capIdx)) cursor.getLong(capIdx).takeIf { it > 0L } else null
            val avail = if (availIdx >= 0 && !cursor.isNull(availIdx)) cursor.getLong(availIdx).takeIf { it >= 0L } else null
            val info = SafCapacityInfo(title = title, totalBytes = total, availableBytes = avail)
            if (rootDocId != null && (treeDocId == rootDocId || treeDocId.startsWith("$rootDocId:") || treeDocId.startsWith(rootDocId))) {
              return@runCatching info
            }
            if (fallback == null) fallback = info
          }
          fallback ?: SafCapacityInfo()
        } ?: SafCapacityInfo()
    }.getOrDefault(SafCapacityInfo())
  }

  fun listChildren(parentDocUriString: String, treeUriString: String, parentDocId: String): List<StorageItem> {
    val treeUri = Uri.parse(treeUriString)
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
    val projection =
      arrayOf(
        Document.COLUMN_DOCUMENT_ID,
        Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE,
        Document.COLUMN_SIZE,
        Document.COLUMN_LAST_MODIFIED,
      )

    val items = mutableListOf<StorageItem>()
    try {
      resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
        val idIdx = cursor.getColumnIndex(Document.COLUMN_DOCUMENT_ID)
        val nameIdx = cursor.getColumnIndex(Document.COLUMN_DISPLAY_NAME)
        val mimeIdx = cursor.getColumnIndex(Document.COLUMN_MIME_TYPE)
        val sizeIdx = cursor.getColumnIndex(Document.COLUMN_SIZE)
        val modIdx = cursor.getColumnIndex(Document.COLUMN_LAST_MODIFIED)

        while (cursor.moveToNext()) {
          val docId = if (idIdx >= 0 && !cursor.isNull(idIdx)) cursor.getString(idIdx) else continue
          val name =
            if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else docId
          val mime =
            if (mimeIdx >= 0 && !cursor.isNull(mimeIdx)) {
              cursor.getString(mimeIdx)
            } else {
              "application/octet-stream"
            }
          val isDir = mime == Document.MIME_TYPE_DIR
          val size =
            if (!isDir && sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
              cursor.getLong(sizeIdx).takeIf { it >= 0L }
            } else {
              null
            }
          val modified =
            if (modIdx >= 0 && !cursor.isNull(modIdx)) {
              cursor.getLong(modIdx).takeIf { it > 0L }
            } else {
              null
            }
          val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
          val ext = FileFormatUtils.extractExtension(name, isDir)
          val normalizedMime =
            if (isDir) "inode/directory"
            else if (mime == "application/octet-stream" && !ext.isNullOrBlank()) resolveMimeType(ext)
            else mime

          items.add(
            StorageItem(
              path = docUri.toString(),
              parentPath = parentDocUriString,
              displayName = name,
              extension = ext,
              mimeType = normalizedMime,
              sizeBytes = size,
              lastModifiedMillis = modified,
              isDirectory = isDir,
              isSaf = true,
              safTreeUri = treeUriString,
              safDocumentId = docId,
            ),
          )
        }
      } ?: throw IOException("外部ストレージの内容を取得できませんでした")
    } catch (se: SecurityException) {
      throw SecurityException("この外部ストレージへのアクセス権限がないか、メディアが取り外されました", se)
    }

    return items.sortedWith(
      compareBy<StorageItem> { !it.isDirectory }
        .thenBy { it.displayName.lowercase(Locale.ROOT) },
    )
  }

  fun querySingleDocumentItem(
    treeUriString: String,
    docId: String,
  ): StorageItem? {
    val treeUri = Uri.parse(treeUriString)
    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
    val projection =
      arrayOf(
        Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE,
        Document.COLUMN_SIZE,
        Document.COLUMN_LAST_MODIFIED,
      )
    return runCatching {
      resolver.query(docUri, projection, null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        val nameIdx = cursor.getColumnIndex(Document.COLUMN_DISPLAY_NAME)
        val mimeIdx = cursor.getColumnIndex(Document.COLUMN_MIME_TYPE)
        val sizeIdx = cursor.getColumnIndex(Document.COLUMN_SIZE)
        val modIdx = cursor.getColumnIndex(Document.COLUMN_LAST_MODIFIED)
        val name =
          if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else docId
        val mime =
          if (mimeIdx >= 0 && !cursor.isNull(mimeIdx)) cursor.getString(mimeIdx) else Document.MIME_TYPE_DIR
        val isDir = mime == Document.MIME_TYPE_DIR
        val size =
          if (!isDir && sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
            cursor.getLong(sizeIdx).takeIf { it >= 0L }
          } else {
            null
          }
        val modified =
          if (modIdx >= 0 && !cursor.isNull(modIdx)) {
            cursor.getLong(modIdx).takeIf { it > 0L }
          } else {
            null
          }
        val ext = FileFormatUtils.extractExtension(name, isDir)
        val normalizedMime =
          if (isDir) "inode/directory"
          else if (mime == "application/octet-stream" && !ext.isNullOrBlank()) resolveMimeType(ext)
          else mime
        val parentDocId = docId.substringBeforeLast('/', "")
        val parentPath =
          if (parentDocId.isNotEmpty() && parentDocId != docId) {
            DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId).toString()
          } else {
            treeUriString
          }
        StorageItem(
          path = docUri.toString(),
          parentPath = parentPath,
          displayName = name,
          extension = ext,
          mimeType = normalizedMime,
          sizeBytes = size,
          lastModifiedMillis = modified,
          isDirectory = isDir,
          isSaf = true,
          safTreeUri = treeUriString,
          safDocumentId = docId,
        )
      }
    }.getOrNull()
  }

  fun queryExifCreatedMillis(uriString: String, mimeType: String): Long? {
    if (!mimeType.startsWith("image/")) return null
    return runCatching {
      resolver.openInputStream(Uri.parse(uriString))?.use { stream ->
        val exif = ExifInterface(stream)
        val raw =
          exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
        FileFormatUtils.parseExifDateTime(raw)
      }
    }.getOrNull()
  }

  fun createDocument(
    parentUriString: String,
    treeUriString: String,
    parentDocId: String,
    name: String,
    isDirectory: Boolean,
  ): StorageItem {
    val parentUri = Uri.parse(parentUriString)
    val mime =
      if (isDirectory) Document.MIME_TYPE_DIR
      else resolveMimeType(FileFormatUtils.extractExtension(name, isDirectory = false))
    val createdUri =
      DocumentsContract.createDocument(resolver, parentUri, mime, name)
        ?: throw IOException("ドキュメントの作成に失敗しました（書き込み権限がない可能性があります）")

    val createdDocId = DocumentsContract.getDocumentId(createdUri)
    val ext = FileFormatUtils.extractExtension(name, isDirectory)
    return StorageItem(
      path = createdUri.toString(),
      parentPath = parentUriString,
      displayName = queryDisplayName(createdUri) ?: name,
      extension = ext,
      mimeType = if (isDirectory) "inode/directory" else mime,
      sizeBytes = if (isDirectory) null else 0L,
      lastModifiedMillis = System.currentTimeMillis(),
      isDirectory = isDirectory,
      isSaf = true,
      safTreeUri = treeUriString,
      safDocumentId = createdDocId,
    )
  }

  fun renameDocument(item: StorageItem, newName: String): StorageItem {
    val docUri = Uri.parse(item.path)
    val renamedUri =
      DocumentsContract.renameDocument(resolver, docUri, newName)
        ?: throw IOException("名前の変更に失敗しました")
    val actualName = queryDisplayName(renamedUri)
      ?: throw IOException("変更後の名前を確認できませんでした")
    if (actualName != newName) {
      throw IOException("名前を「$newName」に変更できませんでした（現在: $actualName）")
    }
    val newDocId = DocumentsContract.getDocumentId(renamedUri)
    val ext = FileFormatUtils.extractExtension(actualName, item.isDirectory)
    val mime = if (item.isDirectory) "inode/directory" else resolveMimeType(ext)
    return item.copy(
      path = renamedUri.toString(),
      displayName = actualName,
      extension = ext,
      mimeType = mime,
      lastModifiedMillis = System.currentTimeMillis(),
      safDocumentId = newDocId,
    )
  }

  fun deleteDocument(docUriString: String): Boolean {
    return runCatching {
      DocumentsContract.deleteDocument(resolver, Uri.parse(docUriString))
    }.getOrDefault(false)
  }

  fun tryMoveWithinSameTree(
    item: StorageItem,
    targetParentDocUriString: String,
  ): StorageItem? {
    val srcDocUri = Uri.parse(item.path)
    val srcParentUri = Uri.parse(item.parentPath)
    val targetParentUri = Uri.parse(targetParentDocUriString)
    return runCatching {
      val movedUri = DocumentsContract.moveDocument(resolver, srcDocUri, srcParentUri, targetParentUri)
        ?: return@runCatching null
      val newDocId = DocumentsContract.getDocumentId(movedUri)
      item.copy(
        path = movedUri.toString(),
        parentPath = targetParentDocUriString,
        safDocumentId = newDocId,
      )
    }.getOrNull()
  }

  fun copyStreamWithProgress(
    input: InputStream,
    output: OutputStream,
    totalBytes: Long,
    onProgress: (Float?) -> Unit,
  ): Long {
    val buffer = ByteArray(64 * 1024)
    var copied = 0L
    var lastEmitted = -1f
    if (totalBytes <= 0L) {
      onProgress(null)
    } else {
      lastEmitted = 0f
      onProgress(0f)
    }
    while (true) {
      val read = input.read(buffer)
      if (read == -1) break
      output.write(buffer, 0, read)
      copied += read
      if (totalBytes > 0L) {
        val nextProgress = (copied.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
        if (nextProgress - lastEmitted >= 0.005f || copied >= totalBytes) {
          lastEmitted = nextProgress
          onProgress(nextProgress)
        }
      }
    }
    output.flush()
    return copied
  }

  fun openInputStream(docUriString: String): InputStream {
    return resolver.openInputStream(Uri.parse(docUriString))
      ?: throw IOException("ファイルを読み込めませんでした")
  }

  fun openOutputStream(docUriString: String, mode: String = "w"): OutputStream {
    return resolver.openOutputStream(Uri.parse(docUriString), mode)
      ?: throw IOException("ファイルに書き込めませんでした")
  }

  fun readBytes(docUriString: String, maxBytes: Int): Pair<ByteArray, Boolean> {
    return openInputStream(docUriString).use { input ->
      val buffer = ByteArray(16 * 1024)
      val out = ByteArrayOutputStream()
      var total = 0
      var truncated = false
      while (true) {
        val toRead = minOf(buffer.size, maxBytes - total)
        if (toRead <= 0) {
          if (input.read() != -1) truncated = true
          break
        }
        val read = input.read(buffer, 0, toRead)
        if (read == -1) break
        out.write(buffer, 0, read)
        total += read
      }
      out.toByteArray() to truncated
    }
  }

  fun writeBytes(docUriString: String, bytes: ByteArray) {
    val stream =
      runCatching { resolver.openOutputStream(Uri.parse(docUriString), "wt") }.getOrNull()
        ?: resolver.openOutputStream(Uri.parse(docUriString), "w")
        ?: throw IOException("ファイルへの書き込みストリームを開けませんでした")
    stream.use { out ->
      out.write(bytes)
      out.flush()
    }
  }

  fun queryDisplayName(uri: Uri): String? {
    return runCatching {
      resolver.query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
          val idx = c.getColumnIndex(Document.COLUMN_DISPLAY_NAME)
          if (idx >= 0 && !c.isNull(idx)) c.getString(idx) else null
        } else {
          null
        }
      }
    }.getOrNull()
  }

  fun parseSafContext(uriString: String): Pair<String, String>? {
    val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
    val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
    val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrDefault(treeDocId)
    val authority = uri.authority ?: return null
    val treeUri = DocumentsContract.buildTreeDocumentUri(authority, treeDocId)
    return treeUri.toString() to docId
  }

  companion object {
    fun resolveMimeType(extension: String?): String {
      if (extension.isNullOrBlank()) return "application/octet-stream"
      val lower = extension.lowercase(Locale.ROOT)
      when (lower) {
        "apk" -> return "application/vnd.android.package-archive"
        "opus" -> return "audio/opus"
        "ogg" -> return "audio/ogg"
        "flac" -> return "audio/flac"
        "m4a" -> return "audio/mp4"
        "aac" -> return "audio/aac"
        "wav" -> return "audio/wav"
        "3gp" -> return "audio/3gpp"
        "amr" -> return "audio/amr"
      }
      return MimeTypeMap.getSingleton().getMimeTypeFromExtension(lower)
        ?: "application/octet-stream"
    }
  }
}
