package com.example.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

object FileOpener {

  sealed interface OpenResult {
    data object Launched : OpenResult

    data class NoHandler(val mimeType: String) : OpenResult

    data class Error(val message: String) : OpenResult
  }

  fun openWithSystemApp(context: Context, item: StorageItem): OpenResult {
    if (item.isDirectory) return OpenResult.Error("フォルダは外部アプリで開けません")
    val file = File(item.path)
    if (!file.exists()) {
      return OpenResult.Error("ファイルが見つかりません")
    }

    return try {
      val contentUri =
        FileProvider.getUriForFile(
          context,
          "${context.packageName}.fileprovider",
          file,
        )
      val mime = item.mimeType.ifBlank { "*/*" }
      val viewIntent =
        Intent(Intent.ACTION_VIEW).apply {
          setDataAndType(contentUri, mime)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      // Launching ACTION_VIEW directly preserves Android's standard "Just once / Always" resolver
      context.startActivity(viewIntent)
      OpenResult.Launched
    } catch (_: ActivityNotFoundException) {
      OpenResult.NoHandler(item.mimeType.ifBlank { "*/*" })
    } catch (e: Exception) {
      OpenResult.Error(e.localizedMessage ?: "ファイルを開けませんでした")
    }
  }
}
