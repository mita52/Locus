package com.example.data

import android.app.PendingIntent
import java.io.File
import java.util.Locale

data class CloudDriveAccount(
  val email: String? = null,
  val displayName: String? = null,
  val photoUrl: String? = null,
  val quotaTotalBytes: Long? = null,
  val quotaUsedBytes: Long? = null,
  val isConnected: Boolean = false,
) {
  val quotaAvailableBytes: Long?
    get() =
      if (quotaTotalBytes != null && quotaUsedBytes != null && quotaTotalBytes > 0L) {
        (quotaTotalBytes - quotaUsedBytes).coerceAtLeast(0L)
      } else {
        null
      }
}

class GoogleDriveAuthResolutionException(
  val pendingIntent: PendingIntent,
  message: String = "Google ドライブのアクセス許可が必要です",
) : Exception(message)

class GoogleDriveReauthRequiredException(
  message: String = "Google ドライブの再認証が必要です",
) : Exception(message)

interface CloudAccountStore {
  fun currentAccount(): CloudDriveAccount?

  suspend fun saveAccount(account: CloudDriveAccount)

  suspend fun clearAccount()
}

interface CloudDriveClient {
  fun isConnected(): Boolean

  fun currentAccount(): CloudDriveAccount?

  suspend fun listChildren(folderId: String): Result<List<StorageItem>>

  suspend fun listSubfolders(folderId: String): Result<List<StorageItem>>

  suspend fun searchFiles(
    query: String,
    parentFolderId: String? = null,
  ): Result<List<StorageItem>>

  suspend fun getFileMetadata(fileId: String): Result<StorageItem>

  suspend fun createEntry(
    parentFolderId: String,
    name: String,
    isDirectory: Boolean,
  ): CreateEntryResult

  suspend fun renameFile(
    fileId: String,
    newName: String,
  ): Result<StorageItem>

  suspend fun trashFile(fileId: String): Result<Unit>

  suspend fun moveFile(
    fileId: String,
    fromParentId: String?,
    toParentId: String,
    newName: String? = null,
  ): Result<StorageItem>

  suspend fun copyFile(
    fileId: String,
    toParentId: String,
    newName: String,
  ): Result<StorageItem>

  suspend fun uploadFile(
    parentFolderId: String,
    fileName: String,
    mimeType: String,
    sourceFile: File,
    onProgress: (Float?) -> Unit = {},
  ): Result<StorageItem>

  suspend fun updateFileContent(
    fileId: String,
    mimeType: String,
    bytes: ByteArray,
  ): Result<Unit>

  suspend fun downloadToFile(
    item: StorageItem,
    destFile: File,
    onProgress: (Float?) -> Unit = {},
  ): Result<File>

  suspend fun readBytes(
    item: StorageItem,
    maxBytes: Int,
  ): Result<Pair<ByteArray, Boolean>>

  suspend fun fetchThumbnailBytes(thumbnailUrl: String): ByteArray?

  suspend fun refreshAccountInfo(): Result<CloudDriveAccount>

  suspend fun disconnect(): Result<Unit>
}

object GoogleDrivePathUtils {
  const val SCHEME = "gdrive://"
  const val DRIVE_ROOT_ID = "root"
  const val DRIVE_ROOT_PATH = "${SCHEME}${DRIVE_ROOT_ID}"
  const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"

  private val WORKSPACE_EXPORT_MAP =
    mapOf(
      "application/vnd.google-apps.document" to ("application/pdf" to "pdf"),
      "application/vnd.google-apps.spreadsheet" to ("text/csv" to "csv"),
      "application/vnd.google-apps.presentation" to ("application/pdf" to "pdf"),
      "application/vnd.google-apps.drawing" to ("image/png" to "png"),
    )

  fun isCloudPath(path: String): Boolean = path.startsWith(SCHEME)

  fun filePathForId(fileId: String): String {
    val cleanId = fileId.removePrefix(SCHEME).trim('/')
    return if (cleanId.isEmpty()) DRIVE_ROOT_PATH else "$SCHEME$cleanId"
  }

  fun extractFileId(path: String): String? {
    if (!path.startsWith(SCHEME)) return null
    val raw = path.removePrefix(SCHEME).trim('/')
    return raw.ifEmpty { DRIVE_ROOT_ID }
  }

  fun isGoogleWorkspaceMime(mimeType: String): Boolean =
    mimeType.lowercase(Locale.ROOT).startsWith("application/vnd.google-apps.") &&
      mimeType.lowercase(Locale.ROOT) != FOLDER_MIME_TYPE

  fun resolveWorkspaceExport(mimeType: String): Pair<String, String>? =
    WORKSPACE_EXPORT_MAP[mimeType.lowercase(Locale.ROOT)]

  fun buildStorageRoot(account: CloudDriveAccount?): StorageRoot {
    val label =
      if (!account?.email.isNullOrBlank()) {
        "Google ドライブ (${account?.email})"
      } else {
        "Google ドライブ"
      }
    return StorageRoot(
      path = DRIVE_ROOT_PATH,
      displayName = label,
      kind = StorageKind.GOOGLE_DRIVE,
      totalBytes = account?.quotaTotalBytes,
      availableBytes = account?.quotaAvailableBytes,
      isSaf = false,
      accountEmail = account?.email,
    )
  }
}
