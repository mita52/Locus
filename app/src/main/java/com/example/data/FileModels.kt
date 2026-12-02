package com.example.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class StorageKind {
  INTERNAL,
  EXTERNAL_VOLUME,
  SAF_TREE,
}

data class UnmountedExternalVolume(
  val id: String,
  val displayName: String,
  val isRemovable: Boolean,
  val isUsb: Boolean,
)

data class StorageRoot(
  val path: String,
  val displayName: String,
  val kind: StorageKind = StorageKind.INTERNAL,
  val totalBytes: Long? = null,
  val availableBytes: Long? = null,
  val isSaf: Boolean = false,
  val treeUriString: String? = null,
  val rootDocumentId: String? = null,
  val accessNote: String? = null,
)

data class BreadcrumbNode(
  val path: String,
  val displayName: String,
  val isSaf: Boolean = false,
  val safTreeUri: String? = null,
  val safDocumentId: String? = null,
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
  val isSaf: Boolean = false,
  val safTreeUri: String? = null,
  val safDocumentId: String? = null,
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
  val wasSaf: Boolean = false,
  val originalSafTreeUri: String? = null,
  val originalSafParentDocId: String? = null,
)

data class BatchOperationResult(
  val succeededCount: Int,
  val failedReasons: List<String>,
)

enum class TransferMode {
  MOVE,
  COPY,
}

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

sealed interface RenameResult {
  data class Success(val renamedItem: StorageItem) : RenameResult

  data class Failure(val reason: String) : RenameResult
}

sealed interface CreateEntryResult {
  data class Success(val createdItem: StorageItem) : CreateEntryResult

  data class Failure(val reason: String) : CreateEntryResult
}

enum class ViewerType {
  IMAGE,
  VIDEO,
  AUDIO,
  TEXT,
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
  APPS,
  ARCHIVES,
  RECENT,
  TRASH,
  OTHER,
}

data class InstalledAppInfo(
  val packageName: String,
  val appName: String,
  val versionName: String?,
  val versionCode: Long,
  val isSystemApp: Boolean,
  val apkSizeBytes: Long?,
  val installedTimeMillis: Long,
  val lastUpdateTimeMillis: Long,
  val sourceApkPath: String?,
  val hasLaunchIntent: Boolean,
)

enum class AppThemeMode {
  SYSTEM,
  LIGHT,
  DARK,
}

enum class FileViewMode {
  LIST,
  GRID,
}

enum class VideoQualityPreset {
  AUTO,
  HIGH_1080P,
  STANDARD_720P,
  LOW_480P,
}

enum class VideoOrientationMode {
  AUTO,
  PORTRAIT,
  LANDSCAPE,
}

data class AppSettings(
  val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
  val viewMode: FileViewMode = FileViewMode.LIST,
  val showExtensions: Boolean = true,
  val showSystemApps: Boolean = false,
  val videoLoopEnabled: Boolean = false,
  val videoSeekSeconds: Int = DEFAULT_VIDEO_SEEK_SECONDS,
  val videoQuality: VideoQualityPreset = VideoQualityPreset.AUTO,
  val videoOrientationMode: VideoOrientationMode = VideoOrientationMode.AUTO,
) {
  companion object {
    const val DEFAULT_VIDEO_SEEK_SECONDS = 5
    val VIDEO_SEEK_SECONDS_OPTIONS = listOf(3, 5, 10, 15, 30)
    val VIDEO_PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
  }
}

object FileFormatUtils {

  private val IMAGE_VIEWER_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif")
  private val VIDEO_VIEWER_EXTENSIONS = setOf("mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v")
  private val AUDIO_VIEWER_EXTENSIONS = setOf("mp3", "wav", "flac", "aac", "m4a", "ogg", "opus")
  private val TEXT_VIEWER_EXTENSIONS = setOf("txt", "md", "json", "xml", "csv")

  fun detectViewerType(item: StorageItem): ViewerType? {
    if (item.isDirectory) return null
    val ext = item.extension?.lowercase(Locale.ROOT).orEmpty()
    val mime = item.mimeType.lowercase(Locale.ROOT)
    return when {
      ext in IMAGE_VIEWER_EXTENSIONS ||
        mime in setOf("image/png", "image/jpeg", "image/webp", "image/gif") -> ViewerType.IMAGE
      ext in VIDEO_VIEWER_EXTENSIONS || mime.startsWith("video/") -> ViewerType.VIDEO
      ext in AUDIO_VIEWER_EXTENSIONS || mime.startsWith("audio/") -> ViewerType.AUDIO
      ext in TEXT_VIEWER_EXTENSIONS ||
        mime in
          setOf(
            "text/plain",
            "text/markdown",
            "application/json",
            "text/xml",
            "application/xml",
            "text/csv",
            "text/comma-separated-values",
          ) -> ViewerType.TEXT
      else -> null
    }
  }

  fun extractExtension(displayName: String, isDirectory: Boolean): String? {
    if (isDirectory) return null
    val lastDot = displayName.lastIndexOf('.')
    if (lastDot <= 0 || lastDot == displayName.length - 1) return null
    return displayName.substring(lastDot + 1).lowercase(Locale.ROOT)
  }

  fun splitStemAndExtension(displayName: String, isDirectory: Boolean): Pair<String, String> {
    if (isDirectory) return displayName to ""
    val lastDot = displayName.lastIndexOf('.')
    if (lastDot <= 0 || lastDot == displayName.length - 1) return displayName to ""
    return displayName.substring(0, lastDot) to displayName.substring(lastDot + 1)
  }

  fun buildFileName(stem: String, extension: String?): String {
    val cleanStem = stem.trim()
    val cleanExt = extension?.trim()?.trimStart('.')?.lowercase(Locale.ROOT).orEmpty()
    return if (cleanExt.isEmpty()) cleanStem else "$cleanStem.$cleanExt"
  }

  fun validateEntryName(name: String): String? {
    val trimmed = name.trim()
    return when {
      trimmed.isEmpty() -> "名前を入力してください"
      trimmed == "." || trimmed == ".." -> "「.」や「..」は名前に使用できません"
      trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains('\u0000') ->
        "名前に「/」「\\」などの記号は使用できません"
      else -> null
    }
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
      FileCategory.APK, FileCategory.FOLDER, FileCategory.OTHER -> ManagementCategory.OTHER
      FileCategory.ARCHIVE -> ManagementCategory.ARCHIVES
    }
  }
}
