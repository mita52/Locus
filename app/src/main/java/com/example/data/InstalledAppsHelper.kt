package com.example.data

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.util.Locale

object InstalledAppsHelper {

  fun countInstalledApps(context: Context, includeSystemApps: Boolean): Int {
    val pm = context.packageManager
    val packages = fetchInstalledPackages(pm)
    var count = 0
    for (pkg in packages) {
      val appInfo = pkg.applicationInfo ?: continue
      val isSystem = isSystemApplication(appInfo)
      if (!includeSystemApps && isSystem) continue
      count++
    }
    return count
  }

  fun listInstalledApps(context: Context, includeSystemApps: Boolean): List<InstalledAppInfo> {
    val pm = context.packageManager
    val packages = fetchInstalledPackages(pm)
    val result = ArrayList<InstalledAppInfo>(packages.size)
    val canQueryUsageStats = hasUsageStatsPermission(context)
    val storageStatsManager =
      if (canQueryUsageStats && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.getSystemService(StorageStatsManager::class.java)
      } else {
        null
      }

    for (pkg in packages) {
      val appInfo = pkg.applicationInfo ?: continue
      val isSystem = isSystemApplication(appInfo)
      if (!includeSystemApps && isSystem) continue

      val packageName = pkg.packageName
      if (packageName.isBlank()) continue
      val label =
        runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrNull()
          ?.takeIf { it.isNotBlank() } ?: packageName

      val sourcePath = appInfo.publicSourceDir ?: appInfo.sourceDir
      val apkBytes = computeApkSizeBytes(appInfo)
      val sizeBytes =
        if (storageStatsManager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          queryPackageTotalStorageBytes(storageStatsManager, appInfo, packageName) ?: apkBytes
        } else {
          apkBytes
        }
      val hasLaunchIntent =
        runCatching { pm.getLaunchIntentForPackage(packageName) != null }.getOrDefault(false)

      result.add(
        InstalledAppInfo(
          packageName = packageName,
          appName = label,
          versionName = pkg.versionName,
          versionCode = PackageInfoCompat.getLongVersionCode(pkg),
          isSystemApp = isSystem,
          apkSizeBytes = sizeBytes,
          installedTimeMillis = pkg.firstInstallTime,
          lastUpdateTimeMillis = pkg.lastUpdateTime,
          sourceApkPath = sourcePath,
          hasLaunchIntent = hasLaunchIntent,
        ),
      )
    }

    return result.sortedWith(
      compareBy<InstalledAppInfo> { it.appName.lowercase(Locale.getDefault()) }
        .thenBy { it.packageName },
    )
  }

  fun launchApp(context: Context, packageName: String): Boolean {
    return runCatching {
      val launchIntent =
        context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return false
      context.startActivity(launchIntent)
      true
    }.getOrDefault(false)
  }

  fun openAppSystemSettings(context: Context, packageName: String): Boolean {
    return runCatching {
      val intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
          data = Uri.parse("package:$packageName")
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(intent)
      true
    }.getOrDefault(false)
  }

  private fun isSystemApplication(appInfo: ApplicationInfo): Boolean {
    return (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
      (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
  }

  @Suppress("DEPRECATION")
  private fun fetchInstalledPackages(pm: PackageManager): List<PackageInfo> {
    return runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
      } else {
        pm.getInstalledPackages(0)
      }
    }.getOrDefault(emptyList())
  }

  private fun computeApkSizeBytes(appInfo: ApplicationInfo): Long? {
    var total = 0L
    val basePath = appInfo.publicSourceDir ?: appInfo.sourceDir
    if (!basePath.isNullOrBlank()) {
      val baseFile = File(basePath)
      if (baseFile.exists() && baseFile.isFile) {
        total += baseFile.length()
      }
    }
    val splitPaths = appInfo.splitPublicSourceDirs ?: appInfo.splitSourceDirs
    splitPaths?.forEach { split ->
      if (!split.isNullOrBlank()) {
        val f = File(split)
        if (f.exists() && f.isFile) {
          total += f.length()
        }
      }
    }
    return if (total > 0L) total else null
  }

  private fun hasUsageStatsPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
    return runCatching {
      val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
      @Suppress("DEPRECATION")
      val mode =
        appOps.unsafeCheckOpNoThrow(
          AppOpsManager.OPSTR_GET_USAGE_STATS,
          Process.myUid(),
          context.packageName,
        )
      mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)
  }

  private fun queryPackageTotalStorageBytes(
    statsManager: StorageStatsManager,
    appInfo: ApplicationInfo,
    packageName: String,
  ): Long? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
    return runCatching {
      val uuid = appInfo.storageUuid ?: StorageManager.UUID_DEFAULT
      val stats = statsManager.queryStatsForPackage(uuid, packageName, Process.myUserHandle())
      val total = stats.appBytes + stats.dataBytes
      if (total > 0L) total else null
    }.getOrNull()
  }
}
