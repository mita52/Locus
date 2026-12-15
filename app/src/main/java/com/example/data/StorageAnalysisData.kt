package com.example.data

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

enum class StorageSliceCategory {
  SYSTEM,
  APPS,
  VIDEO,
  IMAGE,
  AUDIO,
  DOCUMENT,
  OTHER,
  FREE,
}

enum class AnalysisFileType {
  VIDEO,
  IMAGE,
  AUDIO,
  DOCUMENT,
  ARCHIVE,
  OTHER,
}

enum class StorageAnalysisChartMode {
  PIE,
  BAR,
}

sealed interface StorageAnalysisDestination {
  data object Overview : StorageAnalysisDestination

  data object LargeFiles : StorageAnalysisDestination

  data object DuplicateFiles : StorageAnalysisDestination

  data object FormatTypePicker : StorageAnalysisDestination

  data class FormatExtensionChart(val fileType: AnalysisFileType) : StorageAnalysisDestination
}

data class StorageCategorySlice(
  val category: StorageSliceCategory,
  val bytes: Long,
  val fileCount: Int = 0,
  val percentage: Float,
)

data class ExtensionUsageStat(
  val extensionLabel: String,
  val fileCount: Int,
  val totalBytes: Long,
  val sizePercentage: Float,
  val countPercentage: Float,
)

data class DuplicateFileGroup(
  val contentHash: String,
  val sizeBytes: Long,
  val files: List<StorageItem>,
) {
  val wastedBytes: Long
    get() = sizeBytes * (files.size - 1).coerceAtLeast(0)
}

data class FileTypeSummary(
  val fileType: AnalysisFileType,
  val fileCount: Int,
  val totalBytes: Long,
  val extensions: List<ExtensionUsageStat>,
)

data class StorageAnalysisReport(
  val totalBytes: Long,
  val usedBytes: Long,
  val availableBytes: Long,
  val scannedFileCount: Int,
  val scannedFilesTotalBytes: Long,
  val slices: List<StorageCategorySlice>,
  val largeFiles: List<StorageItem>,
  val duplicateGroups: List<DuplicateFileGroup>,
  val fileTypeSummaries: Map<AnalysisFileType, FileTypeSummary>,
  val installedAppCount: Int = 0,
  val installedAppsTotalBytes: Long = 0L,
  val hasUsageStatsPermission: Boolean = false,
  val trashBytes: Long = 0L,
  val trashCount: Int = 0,
) {
  val totalReclaimableDuplicateBytes: Long
    get() = duplicateGroups.sumOf { it.wastedBytes }

  companion object {
    val EMPTY =
      StorageAnalysisReport(
        totalBytes = 0L,
        usedBytes = 0L,
        availableBytes = 0L,
        scannedFileCount = 0,
        scannedFilesTotalBytes = 0L,
        slices = emptyList(),
        largeFiles = emptyList(),
        duplicateGroups = emptyList(),
        fileTypeSummaries = emptyMap(),
        installedAppCount = 0,
        installedAppsTotalBytes = 0L,
        hasUsageStatsPermission = false,
        trashBytes = 0L,
        trashCount = 0,
      )
  }
}

object StorageAnalyzer {
  private const val MAX_LARGE_FILES = 100
  private const val QUICK_CHUNK_BYTES = 16 * 1024
  private const val FULL_HASH_THRESHOLD_BYTES = 64 * 1024L

  fun buildReport(
    totalBytes: Long,
    availableBytes: Long,
    files: List<StorageItem>,
    installedApps: List<InstalledAppInfo> = emptyList(),
    trashBytes: Long = 0L,
    trashCount: Int = 0,
    hasUsageStatsPermission: Boolean = false,
    computeSha256: (StorageItem) -> String? = ::defaultSha256,
  ): StorageAnalysisReport {
    val nonDirFiles = files.filter { !it.isDirectory }
    val bytesBySlice = StorageSliceCategory.entries.associateWith { 0L }.toMutableMap()
    val countsBySlice = StorageSliceCategory.entries.associateWith { 0 }.toMutableMap()
    val filesByType = AnalysisFileType.entries.associateWith { mutableListOf<StorageItem>() }

    var scannedTotal = 0L
    for (item in nonDirFiles) {
      val size = (item.sizeBytes ?: 0L).coerceAtLeast(0L)
      scannedTotal += size

      val fileCategory = FileFormatUtils.categorizeFile(false, item.extension, item.mimeType)
      val sliceCat =
        when (fileCategory) {
          FileCategory.VIDEO -> StorageSliceCategory.VIDEO
          FileCategory.IMAGE -> StorageSliceCategory.IMAGE
          FileCategory.AUDIO -> StorageSliceCategory.AUDIO
          FileCategory.DOCUMENT, FileCategory.CODE -> StorageSliceCategory.DOCUMENT
          FileCategory.ARCHIVE, FileCategory.APK, FileCategory.OTHER, FileCategory.FOLDER ->
            StorageSliceCategory.OTHER
        }
      bytesBySlice[sliceCat] = (bytesBySlice[sliceCat] ?: 0L) + size
      countsBySlice[sliceCat] = (countsBySlice[sliceCat] ?: 0) + 1

      val analysisType =
        when (fileCategory) {
          FileCategory.VIDEO -> AnalysisFileType.VIDEO
          FileCategory.IMAGE -> AnalysisFileType.IMAGE
          FileCategory.AUDIO -> AnalysisFileType.AUDIO
          FileCategory.DOCUMENT, FileCategory.CODE -> AnalysisFileType.DOCUMENT
          FileCategory.ARCHIVE -> AnalysisFileType.ARCHIVE
          FileCategory.APK, FileCategory.OTHER, FileCategory.FOLDER -> AnalysisFileType.OTHER
        }
      filesByType[analysisType]?.add(item)
    }

    // Account for locus_trash under OTHER so trashed user files do not inflate SYSTEM
    val safeTrashBytes = trashBytes.coerceAtLeast(0L)
    val safeTrashCount = trashCount.coerceAtLeast(0)
    if (safeTrashBytes > 0L || safeTrashCount > 0) {
      bytesBySlice[StorageSliceCategory.OTHER] =
        (bytesBySlice[StorageSliceCategory.OTHER] ?: 0L) + safeTrashBytes
      countsBySlice[StorageSliceCategory.OTHER] =
        (countsBySlice[StorageSliceCategory.OTHER] ?: 0) + safeTrashCount
    }

    // Group installed apps by UID (when valid) to avoid double-counting shared-UID packages.
    // Code APKs on /system are OS partition files and are excluded from APPS, while any
    // user-data APK (/data) plus app data and cache bytes are included under APPS.
    val uidGroups = LinkedHashMap<String, MutableList<InstalledAppInfo>>()
    for (app in installedApps) {
      val key = if (app.uid >= 0) "uid:${app.uid}" else "pkg:${app.packageName}"
      uidGroups.getOrPut(key) { mutableListOf() }.add(app)
    }

    var appsBytes = 0L
    var appsCount = 0
    for (group in uidGroups.values) {
      val hasUserDataApk =
        group.any { app -> !app.isSystemApp || (app.sourceApkPath?.startsWith("/data/") == true) }
      val withUsageBreakdown = group.firstOrNull { it.appDataBytes != null || it.appCacheBytes != null }
      val uidBytes =
        if (withUsageBreakdown != null) {
          val dataPart = (withUsageBreakdown.appDataBytes ?: 0L).coerceAtLeast(0L)
          val cachePart = (withUsageBreakdown.appCacheBytes ?: 0L).coerceAtLeast(0L)
          val codePart =
            if (hasUserDataApk) {
              (withUsageBreakdown.appCodeBytes ?: withUsageBreakdown.apkSizeBytes ?: 0L).coerceAtLeast(0L)
            } else {
              0L
            }
          codePart + dataPart + cachePart
        } else if (hasUserDataApk) {
          group
            .filter { !it.isSystemApp || (it.sourceApkPath?.startsWith("/data/") == true) }
            .maxOfOrNull { (it.apkSizeBytes ?: 0L).coerceAtLeast(0L) } ?: 0L
        } else {
          0L
        }
      if (hasUserDataApk || uidBytes > 0L) {
        appsBytes += uidBytes
        appsCount +=
          group.count { app ->
            !app.isSystemApp ||
              (app.sourceApkPath?.startsWith("/data/") == true) ||
              ((app.appDataBytes ?: 0L) + (app.appCacheBytes ?: 0L) > 0L)
          }
      }
    }
    bytesBySlice[StorageSliceCategory.APPS] = appsBytes
    countsBySlice[StorageSliceCategory.APPS] = appsCount

    val safeAvail = availableBytes.coerceAtLeast(0L)
    val accountedUsed = scannedTotal + safeTrashBytes + appsBytes
    val effectiveTotal =
      if (totalBytes > 0L) maxOf(totalBytes, accountedUsed + safeAvail)
      else accountedUsed + safeAvail
    val usedBytes = (effectiveTotal - safeAvail).coerceAtLeast(accountedUsed)
    val systemBytes = (usedBytes - accountedUsed).coerceAtLeast(0L)

    bytesBySlice[StorageSliceCategory.SYSTEM] = systemBytes
    bytesBySlice[StorageSliceCategory.FREE] = safeAvail

    val orderedSliceCats =
      listOf(
        StorageSliceCategory.SYSTEM,
        StorageSliceCategory.APPS,
        StorageSliceCategory.VIDEO,
        StorageSliceCategory.IMAGE,
        StorageSliceCategory.AUDIO,
        StorageSliceCategory.DOCUMENT,
        StorageSliceCategory.OTHER,
        StorageSliceCategory.FREE,
      )

    val denominator = effectiveTotal.coerceAtLeast(1L).toFloat()
    val slices =
      orderedSliceCats
        .mapNotNull { cat ->
          val catBytes = bytesBySlice[cat] ?: 0L
          val catCount = countsBySlice[cat] ?: 0
          if (catBytes <= 0L && catCount == 0 && effectiveTotal > 0L) {
            null
          } else {
            StorageCategorySlice(
              category = cat,
              bytes = catBytes,
              fileCount = catCount,
              percentage = (catBytes.toFloat() / denominator) * 100f,
            )
          }
        }

    val largeFiles =
      nonDirFiles
        .filter { (it.sizeBytes ?: 0L) > 0L }
        .sortedWith(
          compareByDescending<StorageItem> { it.sizeBytes ?: 0L }
            .thenBy { it.displayName.lowercase(Locale.ROOT) },
        )
        .take(MAX_LARGE_FILES)

    val duplicateGroups = detectDuplicates(nonDirFiles, computeSha256)

    val fileTypeSummaries =
      AnalysisFileType.entries.associateWith { type ->
        val items = filesByType[type].orEmpty()
        buildFileTypeSummary(type, items)
      }

    return StorageAnalysisReport(
      totalBytes = effectiveTotal,
      usedBytes = usedBytes,
      availableBytes = safeAvail,
      scannedFileCount = nonDirFiles.size,
      scannedFilesTotalBytes = scannedTotal,
      slices = slices,
      largeFiles = largeFiles,
      duplicateGroups = duplicateGroups,
      fileTypeSummaries = fileTypeSummaries,
      installedAppCount = appsCount,
      installedAppsTotalBytes = appsBytes,
      hasUsageStatsPermission = hasUsageStatsPermission,
      trashBytes = safeTrashBytes,
      trashCount = safeTrashCount,
    )
  }

  private fun buildFileTypeSummary(
    fileType: AnalysisFileType,
    items: List<StorageItem>,
  ): FileTypeSummary {
    val totalSize = items.sumOf { (it.sizeBytes ?: 0L).coerceAtLeast(0L) }
    val totalCount = items.size
    val byExtension =
      items.groupBy { item ->
        val raw = item.extension?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (raw.isEmpty()) "拡張子なし" else ".$raw"
      }

    val stats =
      byExtension
        .map { (extLabel, extItems) ->
          val extBytes = extItems.sumOf { (it.sizeBytes ?: 0L).coerceAtLeast(0L) }
          val extCount = extItems.size
          ExtensionUsageStat(
            extensionLabel = extLabel,
            fileCount = extCount,
            totalBytes = extBytes,
            sizePercentage =
              if (totalSize > 0L) (extBytes.toFloat() / totalSize.toFloat()) * 100f
              else if (totalCount > 0) (extCount.toFloat() / totalCount.toFloat()) * 100f
              else 0f,
            countPercentage =
              if (totalCount > 0) (extCount.toFloat() / totalCount.toFloat()) * 100f else 0f,
          )
        }
        .sortedWith(
          compareByDescending<ExtensionUsageStat> { it.totalBytes }
            .thenByDescending { it.fileCount }
            .thenBy { it.extensionLabel },
        )

    return FileTypeSummary(
      fileType = fileType,
      fileCount = totalCount,
      totalBytes = totalSize,
      extensions = stats,
    )
  }

  private fun detectDuplicates(
    files: List<StorageItem>,
    computeSha256: (StorageItem) -> String?,
  ): List<DuplicateFileGroup> {
    val sizeCandidates =
      files
        .filter { (it.sizeBytes ?: 0L) > 0L }
        .groupBy { it.sizeBytes ?: 0L }
        .filter { it.value.size >= 2 }

    val groups = mutableListOf<DuplicateFileGroup>()
    for ((sizeBytes, candidates) in sizeCandidates) {
      val byHash = LinkedHashMap<String, MutableList<StorageItem>>()
      for (candidate in candidates) {
        val hash = computeSha256(candidate) ?: continue
        byHash.getOrPut(hash) { mutableListOf() }.add(candidate)
      }
      for ((hash, matched) in byHash) {
        if (matched.size >= 2) {
          groups.add(
            DuplicateFileGroup(
              contentHash = hash,
              sizeBytes = sizeBytes,
              files = matched.sortedBy { it.path.lowercase(Locale.ROOT) },
            ),
          )
        }
      }
    }
    return groups.sortedWith(
      compareByDescending<DuplicateFileGroup> { it.wastedBytes }
        .thenByDescending { it.sizeBytes },
    )
  }

  fun defaultSha256(item: StorageItem): String? {
    if (item.isDirectory || item.isSaf) return null
    val file = File(item.path)
    if (!file.exists() || !file.isFile || !file.canRead()) return null
    return runCatching {
      val digest = MessageDigest.getInstance("SHA-256")
      val len = file.length()
      if (len <= FULL_HASH_THRESHOLD_BYTES) {
        FileInputStream(file).use { input ->
          val buffer = ByteArray(16 * 1024)
          while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
          }
        }
      } else {
        // Hash full content for exact deduplication on size-matched candidates
        FileInputStream(file).use { input ->
          val buffer = ByteArray(64 * 1024)
          while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
          }
        }
      }
      digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()
  }
}
