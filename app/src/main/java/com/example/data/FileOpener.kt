package com.example.data

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import androidx.annotation.VisibleForTesting
import androidx.core.content.FileProvider
import com.example.R
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object FileOpener {

  private const val SHARED_EXTERNAL_SUBDIR = "shared_external"
  private const val STAGED_CACHE_TTL_MS = 60L * 60L * 1000L

  sealed interface OpenResult {
    data object Launched : OpenResult

    data class NoHandler(val mimeType: String) : OpenResult

    data class Error(val message: String) : OpenResult
  }

  /**
   * Resolves a URI strictly for in-app playback/rendering (Coil, ExoPlayer).
   * Never pass the returned URI to external Intents.
   */
  fun resolveInternalPlaybackUri(item: StorageItem): Uri {
    return if (item.isSaf) {
      Uri.parse(item.path)
    } else {
      Uri.fromFile(File(item.effectiveLocalPath))
    }
  }

  suspend fun resolveShareableUri(context: Context, item: StorageItem): Uri? =
    withContext(Dispatchers.IO) { resolveExternalContentUri(context, item) }

  fun openWithSystemApp(
    context: Context,
    item: StorageItem,
    forceChooser: Boolean = true,
    preResolvedUri: Uri? = null,
  ): OpenResult {
    if (item.isDirectory) return OpenResult.Error("フォルダは外部アプリで開けません")

    val uri = preResolvedUri ?: resolveExternalContentUri(context, item)
      ?: return OpenResult.Error("ファイルが見つかりません")

    return try {
      val mime = item.mimeType.ifBlank { "*/*" }
      val viewIntent =
        Intent(Intent.ACTION_VIEW).apply {
          setDataAndType(uri, mime)
          clipData = ClipData.newRawUri(item.displayName, uri)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          if (context !is Activity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        }

      val resolvedActivities =
        context.packageManager.queryIntentActivities(viewIntent, PackageManager.MATCH_DEFAULT_ONLY)
      if (resolvedActivities.isEmpty() && viewIntent.resolveActivity(context.packageManager) == null) {
        return OpenResult.NoHandler(mime)
      }

      val launchIntent =
        if (forceChooser) {
          Intent.createChooser(viewIntent, context.getString(R.string.open_with_chooser_title)).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
              addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
          }
        } else {
          viewIntent
        }
      context.startActivity(launchIntent)
      OpenResult.Launched
    } catch (_: ActivityNotFoundException) {
      OpenResult.NoHandler(item.mimeType.ifBlank { "*/*" })
    } catch (e: Exception) {
      OpenResult.Error(e.localizedMessage ?: "ファイルを開けませんでした")
    }
  }

  fun shareItem(
    context: Context,
    item: StorageItem,
    preResolvedUri: Uri? = null,
  ): OpenResult {
    if (item.isDirectory) return OpenResult.Error("フォルダ自体は共有できません")

    val uri = preResolvedUri ?: resolveExternalContentUri(context, item)
      ?: return OpenResult.Error("共有対象のファイルが見つかりません")

    return try {
      val mime = item.mimeType.ifBlank { "*/*" }
      val sendIntent =
        Intent(Intent.ACTION_SEND).apply {
          type = mime
          putExtra(Intent.EXTRA_STREAM, uri)
          putExtra(Intent.EXTRA_SUBJECT, item.displayName)
          clipData = ClipData.newRawUri(item.displayName, uri)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      val chooser =
        Intent.createChooser(sendIntent, context.getString(R.string.share_chooser_title)).apply {
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          if (context !is Activity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        }
      context.startActivity(chooser)
      OpenResult.Launched
    } catch (_: ActivityNotFoundException) {
      OpenResult.NoHandler(item.mimeType.ifBlank { "*/*" })
    } catch (e: Exception) {
      OpenResult.Error(e.localizedMessage ?: "共有に失敗しました")
    }
  }

  fun searchWithGoogleLens(
    context: Context,
    item: StorageItem,
    preResolvedUri: Uri? = null,
  ): OpenResult {
    if (item.isDirectory) return OpenResult.Error("フォルダはGoogleレンズで検索できません")

    val uri = preResolvedUri ?: resolveExternalContentUri(context, item)
      ?: return OpenResult.Error("画像ファイルが見つかりません")

    return try {
      val mime = item.mimeType.ifBlank { "image/*" }
      val lensIntent = buildGoogleLensIntent(context, uri, mime)
        ?: return OpenResult.NoHandler(mime)
      lensIntent.component?.packageName?.let { targetPkg ->
        runCatching {
          context.grantUriPermission(targetPkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      }
      context.startActivity(lensIntent)
      OpenResult.Launched
    } catch (_: ActivityNotFoundException) {
      OpenResult.NoHandler("image/*")
    } catch (e: Exception) {
      OpenResult.Error(e.localizedMessage ?: "Googleレンズを起動できませんでした")
    }
  }

  @VisibleForTesting
  internal fun buildGoogleLensIntent(
    context: Context,
    uri: Uri,
    mimeType: String,
  ): Intent? {
    val normalizedMime =
      if (mimeType.lowercase(java.util.Locale.ROOT).startsWith("image/")) mimeType else "image/*"
    val candidatePackages = listOf("com.google.ar.lens", "com.google.android.googlequicksearchbox")
    val pm = context.packageManager

    for (pkg in candidatePackages) {
      val sendIntent =
        Intent(Intent.ACTION_SEND).apply {
          type = normalizedMime
          putExtra(Intent.EXTRA_STREAM, uri)
          clipData = ClipData.newRawUri("google_lens_image", uri)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          setPackage(pkg)
          if (context !is Activity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        }
      val resolved = pm.queryIntentActivities(sendIntent, PackageManager.MATCH_DEFAULT_ONLY)
      if (resolved.isNotEmpty()) {
        val preferred =
          resolved.firstOrNull { info ->
            info.activityInfo?.name?.contains("lens", ignoreCase = true) == true
          } ?: resolved.first()
        val activityInfo = preferred.activityInfo
        if (activityInfo != null) {
          sendIntent.setClassName(activityInfo.packageName, activityInfo.name)
        }
        return sendIntent
      }
    }
    return null
  }

  @VisibleForTesting
  internal fun resolveExternalContentUri(context: Context, item: StorageItem): Uri? {
    val authority = "${context.packageName}.fileprovider"
    if (item.isSaf) {
      val uri = runCatching { Uri.parse(item.path) }.getOrNull() ?: return null
      if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
      if (uri.authority.isNullOrBlank() || uri.authority == authority) return null
      return uri
    }

    if (item.isCloud) {
      val stagedSource =
        item.localCachePath?.let { path ->
          runCatching { File(path).canonicalFile }.getOrNull()
        } ?: return null
      if (!stagedSource.exists() || !stagedSource.isFile || !stagedSource.canRead()) return null
      val sharedCopy = stageExternalVolumeFile(context, stagedSource) ?: return null
      return runCatching { FileProvider.getUriForFile(context, authority, sharedCopy) }.getOrNull()
    }

    val canonical = runCatching { File(item.effectiveLocalPath).canonicalFile }.getOrNull() ?: return null
    val primaryRoot =
      runCatching { Environment.getExternalStorageDirectory().canonicalFile }.getOrNull()
    val externalVolumeRoots = getNonPrimaryExternalVolumeRoots(context)
    val forbiddenRoots = collectForbiddenRoots(context, primaryRoot)

    if (!isAllowedLocalFile(canonical, forbiddenRoots)) return null

    if (primaryRoot != null && isSameOrDescendant(canonical, primaryRoot)) {
      return runCatching { FileProvider.getUriForFile(context, authority, canonical) }.getOrNull()
    }

    if (externalVolumeRoots.any { root -> isSameOrDescendant(canonical, root) }) {
      val stagedFile = stageExternalVolumeFile(context, canonical) ?: return null
      return runCatching { FileProvider.getUriForFile(context, authority, stagedFile) }.getOrNull()
    }

    return null
  }

  @VisibleForTesting
  internal fun isAllowedLocalFile(canonical: File, forbiddenRoots: List<File>): Boolean {
    if (!canonical.exists() || !canonical.isFile || !canonical.canRead()) return false
    if (forbiddenRoots.any { root -> isSameOrDescendant(canonical, root) }) return false
    val segments = canonical.path.split(File.separatorChar)
    if (segments.any { it == "locus_trash" }) return false
    return true
  }

  private fun collectForbiddenRoots(context: Context, primaryRoot: File?): List<File> {
    return buildList {
      runCatching { context.dataDir }.getOrNull()?.let { add(it) }
      runCatching { context.filesDir }.getOrNull()?.let { add(it) }
      runCatching { context.cacheDir }.getOrNull()?.let { add(it) }
      runCatching { context.noBackupFilesDir }.getOrNull()?.let { add(it) }
      runCatching { context.codeCacheDir }.getOrNull()?.let { add(it) }
      runCatching { context.getExternalFilesDir(null) }.getOrNull()?.let { add(it) }
      runCatching { context.externalCacheDir }.getOrNull()?.let { add(it) }
      primaryRoot?.let { ext ->
        add(File(ext, "Android/data/${context.packageName}"))
        add(File(ext, "Android/obb/${context.packageName}"))
      }
    }.mapNotNull { dir -> runCatching { dir.canonicalFile }.getOrNull() }
  }

  private fun getNonPrimaryExternalVolumeRoots(context: Context): List<File> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
    val storageManager = context.getSystemService(StorageManager::class.java) ?: return emptyList()
    return storageManager.storageVolumes.mapNotNull { volume ->
      if (volume.isPrimary) return@mapNotNull null
      val dir = volume.directory ?: return@mapNotNull null
      runCatching { dir.canonicalFile }.getOrNull()
    }
  }

  private fun stageExternalVolumeFile(context: Context, source: File): File? {
    return runCatching {
      val stageRoot = File(context.cacheDir, SHARED_EXTERNAL_SUBDIR).apply {
        if (!exists()) mkdirs()
      }.canonicalFile

      cleanupStaleStagedFiles(stageRoot)

      if (stageRoot.usableSpace <= source.length()) {
        return null
      }

      val entryDir = File(stageRoot, UUID.randomUUID().toString()).apply { mkdirs() }
      val safeName = sanitizeStagedFileName(source.name)
      val dest = File(entryDir, safeName).canonicalFile
      if (!isSameOrDescendant(dest, stageRoot)) {
        entryDir.deleteRecursively()
        return null
      }

      FileInputStream(source).use { input ->
        FileOutputStream(dest).use { output ->
          input.copyTo(output, bufferSize = 64 * 1024)
        }
      }
      dest
    }.getOrNull()
  }

  @VisibleForTesting
  internal fun sanitizeStagedFileName(rawName: String): String {
    return rawName
      .replace(Regex("[/\\\\\\u0000]"), "_")
      .trimStart('.')
      .ifBlank { "shared_file" }
  }

  private fun cleanupStaleStagedFiles(stageRoot: File) {
    val now = System.currentTimeMillis()
    stageRoot.listFiles().orEmpty().forEach { child ->
      if (now - child.lastModified() > STAGED_CACHE_TTL_MS) {
        child.deleteRecursively()
      }
    }
  }

  @VisibleForTesting
  internal fun isSameOrDescendant(target: File, root: File): Boolean {
    val targetPath = target.path
    val rootPath = root.path.trimEnd(File.separatorChar)
    return targetPath == rootPath || targetPath.startsWith("$rootPath${File.separatorChar}")
  }
}

