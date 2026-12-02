package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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

    for (pkg in packages) {
      val appInfo = pkg.applicationInfo ?: continue
      val isSystem = isSystemApplication(appInfo)
      if (!includeSystemApps && isSystem) continue

      val packageName = pkg.packageName ?: continue
      val label =
        runCatching { pm.getApplicationLabel(appInfo)?.toString() }.getOrNull()
          ?.takeIf { it.isNotBlank() } ?: packageName

      val sourcePath = appInfo.publicSourceDir ?: appInfo.sourceDir
      val sizeBytes = computeApkSizeBytes(appInfo)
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
}
