package com.example.data

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.R
import java.io.File

object FileOpener {

  sealed interface OpenResult {
    data object Launched : OpenResult

    data class NoHandler(val mimeType: String) : OpenResult

    data class Error(val message: String) : OpenResult
  }

  fun resolveInternalPlaybackUri(item: StorageItem): Uri {
    return if (item.isSaf) Uri.parse(item.path) else Uri.fromFile(File(item.path))
  }

  fun openWithSystemApp(
    context: Context,
    item: StorageItem,
    forceChooser: Boolean = true,
  ): OpenResult {
    if (item.isDirectory) return OpenResult.Error("フォルダは外部アプリで開けません")

    val uri = resolveExternalContentUri(context, item)
      ?: return OpenResult.Error("ファイルが見つかりません")

    return try {
      val mime = item.mimeType.ifBlank { "*/*" }
      val viewIntent =
        Intent(Intent.ACTION_VIEW).apply {
          setDataAndType(uri, mime)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

      val resolvedActivities =
        context.packageManager.queryIntentActivities(viewIntent, PackageManager.MATCH_DEFAULT_ONLY)
      if (resolvedActivities.isEmpty() && viewIntent.resolveActivity(context.packageManager) == null) {
        return OpenResult.NoHandler(mime)
      }

      val launchIntent =
        if (forceChooser) {
          Intent.createChooser(viewIntent, context.getString(R.string.open_with_chooser_title))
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

  fun shareItem(context: Context, item: StorageItem): OpenResult {
    if (item.isDirectory) return OpenResult.Error("フォルダ自体は共有できません")

    val uri = resolveExternalContentUri(context, item)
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
      val chooser = Intent.createChooser(sendIntent, context.getString(R.string.share_chooser_title))
      context.startActivity(chooser)
      OpenResult.Launched
    } catch (_: ActivityNotFoundException) {
      OpenResult.NoHandler(item.mimeType.ifBlank { "*/*" })
    } catch (e: Exception) {
      OpenResult.Error(e.localizedMessage ?: "共有に失敗しました")
    }
  }

  private fun resolveExternalContentUri(context: Context, item: StorageItem): Uri? {
    if (item.isSaf) {
      return runCatching { Uri.parse(item.path) }.getOrNull()
    }
    val file = File(item.path)
    if (!file.exists()) return null
    return FileProvider.getUriForFile(
      context,
      "${context.packageName}.fileprovider",
      file,
    )
  }
}
