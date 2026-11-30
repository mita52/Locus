package com.example.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class StorageRoot(
  val path: String,
  val displayName: String,
)

data class BreadcrumbNode(
  val path: String,
  val displayName: String,
)

data class StorageItem(
  val path: String,
  val parentPath: String,
  val displayName: String,
  val extension: String?,
  val mimeType: String,
  val sizeBytes: Long?,
  val lastModifiedMillis: Long?,
  val isDirectory: Boolean,
)

data class FileDetailsInfo(
  val item: StorageItem,
  val locationPath: String,
  val createdMillis: Long?,
  val lastModifiedMillis: Long?,
)

data class TrashedEntry(
  val id: String,
  val originalPath: String,
  val originalParentPath: String,
  val originalName: String,
  val trashedPath: String,
  val isDirectory: Boolean,
  val mimeType: String,
  val extension: String?,
  val sizeBytes: Long?,
  val trashedAtMillis: Long,
)

data class BatchOperationResult(
  val succeededCount: Int,
  val failedReasons: List<String>,
)

enum class MoveConflictResolution {
  ASK,
  AUTO_RENAME,
  OVERWRITE,
}

sealed interface MoveResult {
  data class Success(val movedFileName: String, val targetFolderName: String) : MoveResult

  data class Conflict(val existingFileName: String, val suggestedRename: String) : MoveResult

  data class Failure(val reason: String) : MoveResult
}

enum class FileCategory {
  FOLDER,
  IMAGE,
  VIDEO,
  AUDIO,
  DOCUMENT,
  APK,
  ARCHIVE,
  CODE,
  OTHER,
}

enum class ManagementCategory {
  IMAGES,
  VIDEOS,
  AUDIO,
  DOCUMENTS,
  APK,
  ARCHIVES,
  RECENT,
  TRASH,
  OTHER,
}

enum class AppThemeMode {
  SYSTEM,
  LIGHT,
  DARK,
}

enum class FileViewMode {
  LIST,
  GRID,
}

data class AppSettings(
  val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
  val viewMode: FileViewMode = FileViewMode.LIST,
  val showExtensions: Boolean = true,
)

object FileFormatUtils {

  fun extractExtension(displayName: String, isDirectory: Boolean): String? {
    if (isDirectory) return null
    val lastDot = displayName.lastIndexOf('.')
    if (lastDot <= 0 || lastDot == displayName.length - 1) return null
    return displayName.substring(lastDot + 1).lowercase(Locale.ROOT)
  }

  fun formatDisplayName(
    displayName: String,
    isDirectory: Boolean,
    showExtension: Boolean,
  ): String {
    if (showExtension || isDirectory) return displayName
    val lastDot = displayName.lastIndexOf('.')
    if (lastDot <= 0 || lastDot == displayName.length - 1) return displayName
    return displayName.substring(0, lastDot)
  }

  fun generateUniqueFileName(desiredName: String, existingNames: Set<String>): String {
    if (desiredName !in existingNames) return desiredName
    val lastDot = desiredName.lastIndexOf('.')
    val hasExtension = lastDot > 0 && lastDot < desiredName.length - 1
    val baseName = if (hasExtension) desiredName.substring(0, lastDot) else desiredName
    val extSuffix = if (hasExtension) desiredName.substring(lastDot) else ""

    var counter = 1
    while (true) {
      val candidate = "$baseName ($counter)$extSuffix"
      if (candidate !in existingNames) return candidate
      counter++
    }
  }

  fun formatFileSize(bytes: Long?): String {
    if (bytes == null || bytes < 0L) return "—"
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
  }

  fun formatExactBytes(bytes: Long?): String? {
    if (bytes == null || bytes < 0L) return null
    return String.format(Locale.US, "%,d bytes", bytes)
  }

  fun formatDateTime(millis: Long?): String? {
    if (millis == null || millis <= 0L) return null
    val formatter = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault())
    return formatter.format(Date(millis))
  }

  fun categorizeFile(isDirectory: Boolean, extension: String?, mimeType: String?): FileCategory {
    if (isDirectory) return FileCategory.FOLDER
    val ext = extension?.lowercase(Locale.ROOT).orEmpty()
    val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()

    return when {
      ext == "apk" || mime == "application/vnd.android.package-archive" -> FileCategory.APK
      mime.startsWith("image/") ||
        ext in setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp", "svg") ->
        FileCategory.IMAGE
      mime.startsWith("video/") || ext in setOf("mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v") ->
        FileCategory.VIDEO
      mime.startsWith("audio/") || ext in setOf("mp3", "wav", "flac", "aac", "m4a", "ogg", "opus") ->
        FileCategory.AUDIO
      ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz") || mime.contains("zip") ->
        FileCategory.ARCHIVE
      ext in setOf("kt", "java", "py", "js", "ts", "json", "xml", "html", "css", "md", "yaml", "yml") ->
        FileCategory.CODE
      mime.startsWith("text/") ||
        mime == "application/pdf" ||
        ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "rtf") ->
        FileCategory.DOCUMENT
      else -> FileCategory.OTHER
    }
  }

  fun mapToManagementCategory(item: StorageItem): ManagementCategory {
    return when (categorizeFile(item.isDirectory, item.extension, item.mimeType)) {
      FileCategory.IMAGE -> ManagementCategory.IMAGES
      FileCategory.VIDEO -> ManagementCategory.VIDEOS
      FileCategory.AUDIO -> ManagementCategory.AUDIO
      FileCategory.DOCUMENT, FileCategory.CODE -> ManagementCategory.DOCUMENTS
      FileCategory.APK -> ManagementCategory.APK
      FileCategory.ARCHIVE -> ManagementCategory.ARCHIVES
      FileCategory.FOLDER, FileCategory.OTHER -> ManagementCategory.OTHER
    }
  }
}
