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

data class FileExtraMetadata(
  val childFolderCount: Int? = null,
  val childFileCount: Int? = null,
  val durationMillis: Long? = null,
  val widthPx: Int? = null,
  val heightPx: Int? = null,
  val bitrateBps: Long? = null,
  val sampleRateHz: Int? = null,
  val mediaTitle: String? = null,
  val mediaArtist: String? = null,
  val mediaAlbum: String? = null,
  val cameraMakeModel: String? = null,
  val exposureSummary: String? = null,
  val gpsLatitude: Double? = null,
  val gpsLongitude: Double? = null,
  val pageCount: Int? = null,
  val textEncoding: String? = null,
  val lineCount: Int? = null,
  val apkPackageName: String? = null,
  val apkVersionName: String? = null,
  val isReadable: Boolean? = null,
  val isWritable: Boolean? = null,
) {
  val hasRichMetadata: Boolean
    get() =
      childFolderCount != null ||
        childFileCount != null ||
        durationMillis != null ||
        (widthPx != null && heightPx != null) ||
        bitrateBps != null ||
        sampleRateHz != null ||
        !mediaTitle.isNullOrBlank() ||
        !mediaArtist.isNullOrBlank() ||
        !mediaAlbum.isNullOrBlank() ||
        !cameraMakeModel.isNullOrBlank() ||
        !exposureSummary.isNullOrBlank() ||
        (gpsLatitude != null && gpsLongitude != null) ||
        pageCount != null ||
        !textEncoding.isNullOrBlank() ||
        lineCount != null ||
        !apkPackageName.isNullOrBlank() ||
        !apkVersionName.isNullOrBlank()
}

data class FileDetailsInfo(
  val item: StorageItem,
  val locationPath: String,
  val createdMillis: Long?,
  val lastModifiedMillis: Long?,
  val extraMetadata: FileExtraMetadata = FileExtraMetadata(),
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
  val firstError: Throwable? = null,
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

  data class Failure(
    val reason: String,
    val errorCause: Throwable? = null,
  ) : MoveResult
}

sealed interface RenameResult {
  data class Success(val renamedItem: StorageItem) : RenameResult

  data class Failure(
    val reason: String,
    val errorCause: Throwable? = null,
  ) : RenameResult
}

sealed interface CreateEntryResult {
  data class Success(val createdItem: StorageItem) : CreateEntryResult

  data class Failure(
    val reason: String,
    val errorCause: Throwable? = null,
  ) : CreateEntryResult
}

enum class ViewerType {
  IMAGE,
  VIDEO,
  AUDIO,
  TEXT,
  PDF,
  ZIP,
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
  DOWNLOADS,
  APPS,
  ARCHIVES,
  RECENT,
  TRASH,
  OTHER;

  val isFolderGrouped: Boolean
    get() = this == IMAGES || this == VIDEOS || this == AUDIO
}

data class CategoryFolderGroup(
  val folderPath: String,
  val folderName: String,
  val parentLocationHint: String,
  val itemCount: Int,
  val latestModifiedMillis: Long?,
  val previewItem: StorageItem?,
  val totalSizeBytes: Long = 0L,
)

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
  val uid: Int = -1,
  val appCodeBytes: Long? = null,
  val appDataBytes: Long? = null,
  val appCacheBytes: Long? = null,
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

enum class UiScalePreset(val scaleFactor: Float) {
  DEFAULT(1.0f),
  COMPACT(0.90f),
  SMALL(0.80f),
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

enum class SortBy {
  DATE_MODIFIED,
  NAME,
  SIZE,
  TYPE,
}

enum class SortOrder {
  ASCENDING,
  DESCENDING,
}

data class AppSettings(
  val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
  val uiScalePreset: UiScalePreset = UiScalePreset.DEFAULT,
  val viewMode: FileViewMode = FileViewMode.LIST,
  val imageCategoryViewMode: FileViewMode = FileViewMode.GRID,
  val videoCategoryViewMode: FileViewMode = FileViewMode.GRID,
  val otherCategoryViewMode: FileViewMode = FileViewMode.LIST,
  val showExtensions: Boolean = true,
  val showHiddenFolders: Boolean = false,
  val showSystemApps: Boolean = false,
  val videoLoopEnabled: Boolean = false,
  val videoSeekSeconds: Int = DEFAULT_VIDEO_SEEK_SECONDS,
  val videoQuality: VideoQualityPreset = VideoQualityPreset.AUTO,
  val videoOrientationMode: VideoOrientationMode = VideoOrientationMode.AUTO,
  val sortBy: SortBy = SortBy.NAME,
  val sortOrder: SortOrder = SortOrder.ASCENDING,
  val mediaGridColumns: Int = DEFAULT_MEDIA_GRID_COLUMNS,
  val hasCompletedOnboarding: Boolean = false,
) {
  fun viewModeForCategory(category: ManagementCategory): FileViewMode =
    when (category) {
      ManagementCategory.IMAGES -> imageCategoryViewMode
      ManagementCategory.VIDEOS -> videoCategoryViewMode
      else -> otherCategoryViewMode
    }

  companion object {
    const val DEFAULT_MEDIA_GRID_COLUMNS = 4
    val MEDIA_GRID_COLUMNS_OPTIONS = listOf(3, 4, 5)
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

  /**
   * Returns true if a folder name represents a hidden/dot folder (e.g. ".thumbnails", ".cache", ".Trash").
   */
  fun isHiddenFolderName(name: String): Boolean {
    val trimmed = name.trim()
    return trimmed.startsWith(".") && trimmed != "." && trimmed != ".."
  }

  /**
   * Returns true if any directory segment in [path] is a hidden folder.
   */
  fun isPathInHiddenFolder(path: String): Boolean {
    val normalized =
      path
        .replace("%2F", "/", ignoreCase = true)
        .replace('\\', '/')
    return normalized.split('/').any { segment ->
      segment.isNotEmpty() && !segment.contains(':') && isHiddenFolderName(segment)
    }
  }

  /**
   * Returns true when [item] is itself a hidden folder or resides inside any hidden folder.
   */
  fun isInsideHiddenFolder(item: StorageItem): Boolean {
    if (item.isDirectory && isHiddenFolderName(item.displayName)) return true
    return isPathInHiddenFolder(item.parentPath)
  }

  fun filterHiddenFolders(
    items: List<StorageItem>,
    showHiddenFolders: Boolean,
  ): List<StorageItem> {
    if (showHiddenFolders) return items
    return items.filterNot { isInsideHiddenFolder(it) }
  }

  fun detectViewerType(item: StorageItem): ViewerType? {
    if (item.isDirectory) return null
    val ext = item.extension?.lowercase(Locale.ROOT).orEmpty()
    val mime = item.mimeType.lowercase(Locale.ROOT)
    return when {
      ext in IMAGE_VIEWER_EXTENSIONS ||
        mime in setOf("image/png", "image/jpeg", "image/webp", "image/gif") -> ViewerType.IMAGE
      ext in VIDEO_VIEWER_EXTENSIONS || mime.startsWith("video/") -> ViewerType.VIDEO
      ext in AUDIO_VIEWER_EXTENSIONS || mime.startsWith("audio/") -> ViewerType.AUDIO
      ext == "pdf" || mime == "application/pdf" -> ViewerType.PDF
      ZipArchiveHelper.detectArchiveKind(item.displayName, item.mimeType) != null -> ViewerType.ZIP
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

  fun searchableName(item: StorageItem): String {
    if (item.isDirectory) return item.displayName
    val ext = item.extension?.trim()?.trimStart('.')
    if (!ext.isNullOrBlank() && !item.displayName.endsWith(".$ext", ignoreCase = true)) {
      return "${item.displayName}.$ext"
    }
    return item.displayName
  }

  fun matchesSearchQuery(item: StorageItem, query: String): Boolean {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return true
    val fullName = searchableName(item)
    if (fullName.contains(trimmed, ignoreCase = true)) return true
    if (item.displayName.contains(trimmed, ignoreCase = true)) return true
    val ext = item.extension?.trim()?.trimStart('.')
    if (!item.isDirectory && !ext.isNullOrBlank()) {
      if (ext.contains(trimmed, ignoreCase = true)) return true
      if (".$ext".contains(trimmed, ignoreCase = true)) return true
    }
    return false
  }

  fun formatLocationHint(
    parentPath: String,
    basePath: String? = null,
    roots: List<StorageRoot> = emptyList(),
  ): String? {
    if (parentPath.isBlank()) return null
    val normalizedParent = parentPath.replace('\\', '/').trimEnd('/')
    if (basePath != null) {
      val normalizedBase = basePath.replace('\\', '/').trimEnd('/')
      if (normalizedParent == normalizedBase) return null
      if (normalizedParent.startsWith("$normalizedBase/")) {
        val rel = normalizedParent.removePrefix("$normalizedBase/").trim('/')
        return if (rel.isEmpty()) null else rel.replace("/", " / ")
      }
    }

    if (parentPath.startsWith("content://")) {
      val safRoot = roots.firstOrNull { it.isSaf && (parentPath == it.path || (!it.treeUriString.isNullOrBlank() && parentPath.startsWith(it.treeUriString.substringBefore("/tree/")))) }
      val decoded =
        runCatching { java.net.URLDecoder.decode(parentPath, "UTF-8") }.getOrDefault(parentPath)
      val docSegment = decoded.substringAfter("/document/", "")
      val rootDocId = safRoot?.rootDocumentId.orEmpty()
      val relativeDoc =
        if (rootDocId.isNotEmpty() && docSegment.startsWith(rootDocId)) {
          docSegment.removePrefix(rootDocId).trim('/')
        } else {
          docSegment.substringAfter(':', "").trim('/')
        }
      val rootLabel = safRoot?.displayName ?: "外部ストレージ"
      return if (relativeDoc.isEmpty()) rootLabel else "$rootLabel / ${relativeDoc.replace("/", " / ")}"
    }

    val matchingLocalRoot =
      roots
        .filter { !it.isSaf }
        .filter { root ->
          val rootAbs = root.path.replace('\\', '/').trimEnd('/')
          normalizedParent == rootAbs || normalizedParent.startsWith("$rootAbs/")
        }
        .maxByOrNull { it.path.length }

    if (matchingLocalRoot != null) {
      val rootAbs = matchingLocalRoot.path.replace('\\', '/').trimEnd('/')
      return if (normalizedParent == rootAbs) {
        matchingLocalRoot.displayName
      } else {
        val rel = normalizedParent.removePrefix("$rootAbs/").trim('/')
        if (rel.isEmpty()) matchingLocalRoot.displayName
        else "${matchingLocalRoot.displayName} / ${rel.replace("/", " / ")}"
      }
    }

    return when {
      normalizedParent.isEmpty() -> "/"
      normalizedParent == "/storage/emulated/0" -> "内部ストレージ"
      normalizedParent.startsWith("/storage/emulated/0/") ->
        "内部ストレージ / ${normalizedParent.removePrefix("/storage/emulated/0/").replace("/", " / ")}"
      normalizedParent.startsWith("/storage/") ->
        normalizedParent.removePrefix("/storage/").replace("/", " / ")
      else -> normalizedParent
    }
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

  private val dateTimeFormatterCache =
    object : ThreadLocal<Pair<Locale, SimpleDateFormat>>() {
      override fun initialValue(): Pair<Locale, SimpleDateFormat> {
        val locale = Locale.getDefault()
        return locale to SimpleDateFormat("yyyy/MM/dd HH:mm", locale)
      }
    }

  private val exifDateFormatterCache =
    object : ThreadLocal<SimpleDateFormat>() {
      override fun initialValue(): SimpleDateFormat =
        SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)
    }

  fun formatDateTime(millis: Long?): String? {
    if (millis == null || millis <= 0L) return null
    val currentLocale = Locale.getDefault()
    val cached = dateTimeFormatterCache.get()
    val formatter =
      if (cached != null && cached.first == currentLocale) {
        cached.second
      } else {
        SimpleDateFormat("yyyy/MM/dd HH:mm", currentLocale).also { fresh ->
          dateTimeFormatterCache.set(currentLocale to fresh)
        }
      }
    return formatter.format(Date(millis))
  }

  fun parseExifDateTime(raw: String?): Long? {
    if (raw.isNullOrBlank()) return null
    return runCatching {
      exifDateFormatterCache.get()?.parse(raw)?.time?.takeIf { it > 0L }
    }.getOrNull()
  }

  fun formatDurationMillis(millis: Long?): String? {
    if (millis == null || millis <= 0L) return null
    val totalSeconds = millis / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
      String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
      String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
  }

  fun formatResolution(widthPx: Int?, heightPx: Int?): String? {
    if (widthPx == null || heightPx == null || widthPx <= 0 || heightPx <= 0) return null
    return "$widthPx × $heightPx px"
  }

  fun formatBitrate(bps: Long?): String? {
    if (bps == null || bps <= 0L) return null
    return if (bps >= 1_000_000L) {
      String.format(Locale.US, "%.1f Mbps", bps / 1_000_000.0)
    } else {
      "${(bps / 1_000L).coerceAtLeast(1L)} kbps"
    }
  }

  fun formatSampleRate(hz: Int?): String? {
    if (hz == null || hz <= 0) return null
    val khz = hz / 1000.0
    return if (hz % 1000 == 0) {
      "${hz / 1000} kHz"
    } else {
      String.format(Locale.US, "%.1f kHz", khz)
    }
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
      ext in setOf("zip", "cbz", "rar", "7z", "tar", "gz", "tgz", "bz2", "tbz2", "tbz", "xz", "txz") ||
        mime.contains("zip") ||
        mime in setOf("application/x-tar", "application/gzip", "application/x-gzip", "application/x-xz", "application/x-bzip2") ->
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

  fun isInDownloadFolder(
    parentPath: String,
    downloadRootPaths: Set<String> = emptySet(),
  ): Boolean {
    val normalizedParent = parentPath.replace('\\', '/').trimEnd('/')
    if (normalizedParent.isEmpty()) return false

    for (root in downloadRootPaths) {
      val normalizedRoot = root.replace('\\', '/').trimEnd('/')
      if (normalizedRoot.isNotEmpty() &&
        (normalizedParent.equals(normalizedRoot, ignoreCase = true) ||
          normalizedParent.startsWith("$normalizedRoot/", ignoreCase = true))
      ) {
        return true
      }
    }

    val segments = normalizedParent.split('/').filter { it.isNotEmpty() }
    return segments.any {
      it.equals("Download", ignoreCase = true) || it.equals("Downloads", ignoreCase = true)
    }
  }

  fun groupItemsByFolder(
    items: List<StorageItem>,
    sortBy: SortBy = SortBy.DATE_MODIFIED,
    sortOrder: SortOrder = SortOrder.DESCENDING,
  ): List<CategoryFolderGroup> {
    if (items.isEmpty()) return emptyList()
    val groups =
      items
        .groupBy { it.parentPath }
        .map { (folderPath, groupItems) ->
          val normalized = folderPath.replace('\\', '/').trimEnd('/')
          val folderName = normalized.substringAfterLast('/').ifBlank { folderPath }
          val parentDir = normalized.substringBeforeLast('/', "")
          val parentHint =
            when {
              parentDir.isEmpty() -> "/"
              parentDir == "/storage/emulated/0" -> "内部ストレージ"
              parentDir.startsWith("/storage/emulated/0/") ->
                "内部ストレージ / ${parentDir.removePrefix("/storage/emulated/0/")}"
              parentDir.startsWith("/storage/") -> parentDir.removePrefix("/storage/")
              else -> parentDir
            }
          val latestModified = groupItems.maxOfOrNull { it.lastModifiedMillis ?: 0L }
          val totalSize = groupItems.sumOf { it.sizeBytes ?: 0L }
          val previewItem =
            groupItems.maxByOrNull { it.lastModifiedMillis ?: 0L } ?: groupItems.firstOrNull()
          CategoryFolderGroup(
            folderPath = folderPath,
            folderName = folderName,
            parentLocationHint = parentHint,
            itemCount = groupItems.size,
            latestModifiedMillis = latestModified,
            previewItem = previewItem,
            totalSizeBytes = totalSize,
          )
        }
    return sortCategoryFolderGroups(groups, sortBy, sortOrder)
  }

  fun sortCategoryFolderGroups(
    groups: List<CategoryFolderGroup>,
    sortBy: SortBy,
    sortOrder: SortOrder,
  ): List<CategoryFolderGroup> {
    if (groups.size <= 1) return groups
    val asc = sortOrder == SortOrder.ASCENDING
    val comparator =
      when (sortBy) {
        SortBy.DATE_MODIFIED -> {
          val base =
            if (asc) {
              compareBy<CategoryFolderGroup> { it.latestModifiedMillis ?: 0L }
            } else {
              compareByDescending<CategoryFolderGroup> { it.latestModifiedMillis ?: 0L }
            }
          base.thenBy { it.folderName.lowercase(Locale.ROOT) }
        }
        SortBy.SIZE -> {
          val base =
            if (asc) {
              compareBy<CategoryFolderGroup> { it.totalSizeBytes }
            } else {
              compareByDescending<CategoryFolderGroup> { it.totalSizeBytes }
            }
          base.thenBy { it.folderName.lowercase(Locale.ROOT) }
        }
        SortBy.NAME, SortBy.TYPE -> {
          if (asc) {
            compareBy<CategoryFolderGroup> { it.folderName.lowercase(Locale.ROOT) }
          } else {
            compareByDescending<CategoryFolderGroup> { it.folderName.lowercase(Locale.ROOT) }
          }
        }
      }
    return groups.sortedWith(comparator)
  }

  fun sortStorageItems(
    items: List<StorageItem>,
    sortBy: SortBy,
    sortOrder: SortOrder,
  ): List<StorageItem> {
    if (items.size <= 1) return items
    val asc = sortOrder == SortOrder.ASCENDING
    val folderFirst = compareBy<StorageItem> { !it.isDirectory }
    val secondary =
      when (sortBy) {
        SortBy.DATE_MODIFIED -> {
          val byDate =
            if (asc) {
              compareBy<StorageItem> { it.lastModifiedMillis ?: 0L }
            } else {
              compareByDescending<StorageItem> { it.lastModifiedMillis ?: 0L }
            }
          byDate.thenBy { it.displayName.lowercase(Locale.ROOT) }
        }
        SortBy.NAME -> {
          if (asc) {
            compareBy<StorageItem> { it.displayName.lowercase(Locale.ROOT) }
          } else {
            compareByDescending<StorageItem> { it.displayName.lowercase(Locale.ROOT) }
          }
        }
        SortBy.SIZE -> {
          val bySize =
            if (asc) {
              compareBy<StorageItem> { it.sizeBytes ?: -1L }
            } else {
              compareByDescending<StorageItem> { it.sizeBytes ?: -1L }
            }
          bySize.thenBy { it.displayName.lowercase(Locale.ROOT) }
        }
        SortBy.TYPE -> {
          val byType =
            if (asc) {
              compareBy<StorageItem> { it.extension?.lowercase(Locale.ROOT).orEmpty() }
                .thenBy { it.mimeType.lowercase(Locale.ROOT) }
            } else {
              compareByDescending<StorageItem> { it.extension?.lowercase(Locale.ROOT).orEmpty() }
                .thenByDescending { it.mimeType.lowercase(Locale.ROOT) }
            }
          byType.thenBy { it.displayName.lowercase(Locale.ROOT) }
        }
      }
    return items.sortedWith(folderFirst.then(secondary))
  }

  fun sortInstalledApps(
    apps: List<InstalledAppInfo>,
    sortBy: SortBy,
    sortOrder: SortOrder,
  ): List<InstalledAppInfo> {
    if (apps.size <= 1) return apps
    val asc = sortOrder == SortOrder.ASCENDING
    val comparator =
      when (sortBy) {
        SortBy.DATE_MODIFIED -> {
          val base =
            if (asc) {
              compareBy<InstalledAppInfo> { it.lastUpdateTimeMillis }
            } else {
              compareByDescending<InstalledAppInfo> { it.lastUpdateTimeMillis }
            }
          base.thenBy { it.appName.lowercase(Locale.ROOT) }
        }
        SortBy.NAME -> {
          if (asc) {
            compareBy<InstalledAppInfo> { it.appName.lowercase(Locale.ROOT) }
          } else {
            compareByDescending<InstalledAppInfo> { it.appName.lowercase(Locale.ROOT) }
          }
        }
        SortBy.SIZE -> {
          val base =
            if (asc) {
              compareBy<InstalledAppInfo> { it.apkSizeBytes ?: 0L }
            } else {
              compareByDescending<InstalledAppInfo> { it.apkSizeBytes ?: 0L }
            }
          base.thenBy { it.appName.lowercase(Locale.ROOT) }
        }
        SortBy.TYPE -> {
          val base =
            if (asc) {
              compareBy<InstalledAppInfo> { it.isSystemApp }
            } else {
              compareByDescending<InstalledAppInfo> { it.isSystemApp }
            }
          base.thenBy { it.appName.lowercase(Locale.ROOT) }
        }
      }
    return apps.sortedWith(comparator)
  }

  fun sortTrashedEntries(
    entries: List<TrashedEntry>,
    sortBy: SortBy,
    sortOrder: SortOrder,
  ): List<TrashedEntry> {
    if (entries.size <= 1) return entries
    val asc = sortOrder == SortOrder.ASCENDING
    val comparator =
      when (sortBy) {
        SortBy.DATE_MODIFIED -> {
          val base =
            if (asc) {
              compareBy<TrashedEntry> { it.trashedAtMillis }
            } else {
              compareByDescending<TrashedEntry> { it.trashedAtMillis }
            }
          base.thenBy { it.originalName.lowercase(Locale.ROOT) }
        }
        SortBy.NAME -> {
          if (asc) {
            compareBy<TrashedEntry> { it.originalName.lowercase(Locale.ROOT) }
          } else {
            compareByDescending<TrashedEntry> { it.originalName.lowercase(Locale.ROOT) }
          }
        }
        SortBy.SIZE -> {
          val base =
            if (asc) {
              compareBy<TrashedEntry> { it.sizeBytes ?: -1L }
            } else {
              compareByDescending<TrashedEntry> { it.sizeBytes ?: -1L }
            }
          base.thenBy { it.originalName.lowercase(Locale.ROOT) }
        }
        SortBy.TYPE -> {
          val base =
            if (asc) {
              compareBy<TrashedEntry> { !it.isDirectory }
                .thenBy { it.extension?.lowercase(Locale.ROOT).orEmpty() }
            } else {
              compareBy<TrashedEntry> { !it.isDirectory }
                .thenByDescending { it.extension?.lowercase(Locale.ROOT).orEmpty() }
            }
          base.thenBy { it.originalName.lowercase(Locale.ROOT) }
        }
      }
    return entries.sortedWith(comparator)
  }
}
