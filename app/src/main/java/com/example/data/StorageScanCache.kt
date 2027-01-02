package com.example.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Process-lifetime in-memory cache for expensive whole-storage scans, trash listings,
 * installed app listings, and storage analysis reports.
 *
 * Entries are never expired automatically by time; they are invalidated strictly by
 * in-app mutations, permission/storage-root changes, or explicit manual refresh actions.
 */
class StorageScanCache {
  private val filesMutex = Mutex()
  private val trashMutex = Mutex()
  private val appsMutex = Mutex()
  private val analysisMutex = Mutex()
  private val stateLock = Any()

  private var allFilesSnapshot: List<StorageItem>? = null
  private var filesDirty: Boolean = true

  private var cachedTrashItems: List<TrashedEntry>? = null
  private var trashDirty: Boolean = true

  private val cachedInstalledApps = mutableMapOf<Boolean, List<InstalledAppInfo>>()
  private var appsDirty: Boolean = true

  private var cachedAnalysisReport: StorageAnalysisReport? = null
  private var analysisDirty: Boolean = true

  private var filesGeneration: Long = 0L
  private var trashGeneration: Long = 0L
  private var appsGeneration: Long = 0L
  private var analysisGeneration: Long = 0L

  fun invalidate(
    filesChanged: Boolean = false,
    trashChanged: Boolean = false,
    appsChanged: Boolean = false,
    analysisChanged: Boolean = false,
    forceAll: Boolean = false,
  ) {
    synchronized(stateLock) {
      if (forceAll || filesChanged) {
        allFilesSnapshot = null
        filesDirty = true
        filesGeneration++
      }
      if (forceAll || trashChanged) {
        cachedTrashItems = null
        trashDirty = true
        trashGeneration++
      }
      if (forceAll || appsChanged) {
        cachedInstalledApps.clear()
        appsDirty = true
        appsGeneration++
      }
      if (forceAll || analysisChanged || filesChanged || trashChanged || appsChanged) {
        cachedAnalysisReport = null
        analysisDirty = true
        analysisGeneration++
      }
    }
  }

  fun peekTrashCount(): Int? =
    synchronized(stateLock) {
      if (!trashDirty) cachedTrashItems?.size else null
    }

  fun peekInstalledAppCount(includeSystemApps: Boolean): Int? =
    synchronized(stateLock) {
      if (!appsDirty) cachedInstalledApps[includeSystemApps]?.size else null
    }

  suspend fun getOrScanAllFiles(loader: suspend () -> List<StorageItem>): List<StorageItem> {
    synchronized(stateLock) {
      val snapshot = allFilesSnapshot
      if (snapshot != null && !filesDirty) return snapshot
    }
    return filesMutex.withLock {
      val startGen =
        synchronized(stateLock) {
          val snapshot = allFilesSnapshot
          if (snapshot != null && !filesDirty) return@withLock snapshot
          filesGeneration
        }
      val loaded = loader()
      synchronized(stateLock) {
        if (filesGeneration == startGen) {
          allFilesSnapshot = loaded
          filesDirty = false
        }
      }
      loaded
    }
  }

  suspend fun getOrLoadTrash(loader: suspend () -> List<TrashedEntry>): List<TrashedEntry> {
    synchronized(stateLock) {
      val snapshot = cachedTrashItems
      if (snapshot != null && !trashDirty) return snapshot
    }
    return trashMutex.withLock {
      val startGen =
        synchronized(stateLock) {
          val snapshot = cachedTrashItems
          if (snapshot != null && !trashDirty) return@withLock snapshot
          trashGeneration
        }
      val loaded = loader()
      synchronized(stateLock) {
        if (trashGeneration == startGen) {
          cachedTrashItems = loaded
          trashDirty = false
        }
      }
      loaded
    }
  }

  suspend fun getOrLoadInstalledApps(
    includeSystemApps: Boolean,
    loader: suspend () -> List<InstalledAppInfo>,
  ): List<InstalledAppInfo> {
    synchronized(stateLock) {
      if (!appsDirty) {
        cachedInstalledApps[includeSystemApps]?.let { return it }
      }
    }
    return appsMutex.withLock {
      val startGen =
        synchronized(stateLock) {
          if (appsDirty) {
            cachedInstalledApps.clear()
            appsDirty = false
          }
          cachedInstalledApps[includeSystemApps]?.let { return@withLock it }
          appsGeneration
        }
      val loaded = loader()
      synchronized(stateLock) {
        if (appsGeneration == startGen) {
          cachedInstalledApps[includeSystemApps] = loaded
        }
      }
      loaded
    }
  }

  suspend fun getOrAnalyzeStorage(
    loader: suspend () -> StorageAnalysisReport,
  ): StorageAnalysisReport {
    synchronized(stateLock) {
      val snapshot = cachedAnalysisReport
      if (snapshot != null && !analysisDirty) return snapshot
    }
    return analysisMutex.withLock {
      val startGen =
        synchronized(stateLock) {
          val snapshot = cachedAnalysisReport
          if (snapshot != null && !analysisDirty) return@withLock snapshot
          analysisGeneration
        }
      val loaded = loader()
      synchronized(stateLock) {
        if (analysisGeneration == startGen) {
          cachedAnalysisReport = loaded
          analysisDirty = false
        }
      }
      loaded
    }
  }
}
