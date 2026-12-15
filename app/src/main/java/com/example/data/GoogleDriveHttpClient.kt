package com.example.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject

class GoogleDriveHttpClient(
  private val accountStore: CloudAccountStore,
  private val tokenProvider: suspend (forceRefresh: Boolean) -> String,
  private val onInvalidateToken: () -> Unit,
  private val onClearAccountOnSignOut: suspend () -> Unit,
  private val httpClient: OkHttpClient = defaultOkHttpClient(),
) : CloudDriveClient {

  companion object {
    private const val API_BASE = "https://www.googleapis.com/drive/v3"
    private const val UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3"
    private const val FILE_FIELDS =
      "id,name,mimeType,size,modifiedTime,thumbnailLink,parents,capabilities(canEdit,canRename,canTrash,canDelete)"
    private const val RESUMABLE_THRESHOLD_BYTES = 4L * 1024L * 1024L

    fun defaultOkHttpClient(): OkHttpClient =
      OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
  }

  override fun isConnected(): Boolean = accountStore.currentAccount()?.isConnected == true

  override fun currentAccount(): CloudDriveAccount? = accountStore.currentAccount()

  override suspend fun refreshAccountInfo(): Result<CloudDriveAccount> =
    withContext(Dispatchers.IO) {
      runCatching {
        val url =
          "$API_BASE/about?fields=" +
            encode("user(displayName,emailAddress,photoLink),storageQuota(limit,usage,usageInDrive)")
        val jsonText = executeJsonGet(url)
        val root = JSONObject(jsonText)
        val user = root.optJSONObject("user")
        val quota = root.optJSONObject("storageQuota")
        val email = user?.optString("emailAddress")?.takeIf { it.isNotBlank() }
        val displayName = user?.optString("displayName")?.takeIf { it.isNotBlank() }
        val photoUrl = user?.optString("photoLink")?.takeIf { it.isNotBlank() }
        val limit = quota?.optString("limit")?.toLongOrNull()?.takeIf { it > 0L }
        val usage = quota?.optString("usage")?.toLongOrNull()?.takeIf { it >= 0L }
        val account =
          CloudDriveAccount(
            email = email,
            displayName = displayName,
            photoUrl = photoUrl,
            quotaTotalBytes = limit,
            quotaUsedBytes = usage,
            isConnected = true,
          )
        accountStore.saveAccount(account)
        account
      }
    }

  override suspend fun listChildren(folderId: String): Result<List<StorageItem>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val cleanId = folderId.ifBlank { GoogleDrivePathUtils.DRIVE_ROOT_ID }
        val q = "'${escapeQueryValue(cleanId)}' in parents and trashed = false"
        queryFilesList(q = q, parentPath = GoogleDrivePathUtils.filePathForId(cleanId))
      }
    }

  override suspend fun listSubfolders(folderId: String): Result<List<StorageItem>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val cleanId = folderId.ifBlank { GoogleDrivePathUtils.DRIVE_ROOT_ID }
        val q =
          "'${escapeQueryValue(cleanId)}' in parents and mimeType = '${GoogleDrivePathUtils.FOLDER_MIME_TYPE}' and trashed = false"
        queryFilesList(q = q, parentPath = GoogleDrivePathUtils.filePathForId(cleanId))
      }
    }

  override suspend fun searchFiles(
    query: String,
    parentFolderId: String?,
  ): Result<List<StorageItem>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@runCatching emptyList()
        val escaped = escapeQueryValue(trimmed)
        val q =
          if (!parentFolderId.isNullOrBlank() && parentFolderId != GoogleDrivePathUtils.DRIVE_ROOT_ID) {
            "'${escapeQueryValue(parentFolderId)}' in parents and name contains '$escaped' and trashed = false"
          } else {
            "name contains '$escaped' and trashed = false"
          }
        val fallbackParent =
          parentFolderId?.let { GoogleDrivePathUtils.filePathForId(it) }
            ?: GoogleDrivePathUtils.DRIVE_ROOT_PATH
        queryFilesList(q = q, parentPath = fallbackParent, useActualParentInItem = true)
      }
    }

  override suspend fun getFileMetadata(fileId: String): Result<StorageItem> =
    withContext(Dispatchers.IO) {
      runCatching {
        val url =
          "$API_BASE/files/${encode(fileId)}?fields=${encode(FILE_FIELDS)}&supportsAllDrives=true"
        val json = JSONObject(executeJsonGet(url))
        val parentId = json.optJSONArray("parents")?.optString(0).orEmpty()
        val parentPath =
          if (parentId.isNotBlank()) GoogleDrivePathUtils.filePathForId(parentId)
          else GoogleDrivePathUtils.DRIVE_ROOT_PATH
        parseFileJson(json, parentPath)
      }
    }

  override suspend fun createEntry(
    parentFolderId: String,
    name: String,
    isDirectory: Boolean,
  ): CreateEntryResult =
    withContext(Dispatchers.IO) {
      try {
        val trimmed = name.trim()
        val validationError = FileFormatUtils.validateEntryName(trimmed)
        if (validationError != null) {
          return@withContext CreateEntryResult.Failure(validationError)
        }
        val cleanParentId = parentFolderId.ifBlank { GoogleDrivePathUtils.DRIVE_ROOT_ID }
        val mime =
          if (isDirectory) GoogleDrivePathUtils.FOLDER_MIME_TYPE
          else SafStorageHelper.resolveMimeType(FileFormatUtils.extractExtension(trimmed, false))
        val bodyJson =
          JSONObject().apply {
            put("name", trimmed)
            put("mimeType", mime)
            put("parents", JSONArray(listOf(cleanParentId)))
          }
        val url = "$API_BASE/files?fields=${encode(FILE_FIELDS)}&supportsAllDrives=true"
        val responseBody =
          executeJsonMutation(
            method = "POST",
            url = url,
            jsonBody = bodyJson.toString(),
          )
        val item = parseFileJson(JSONObject(responseBody), GoogleDrivePathUtils.filePathForId(cleanParentId))
        CreateEntryResult.Success(item)
      } catch (e: Exception) {
        CreateEntryResult.Failure(
          reason = e.localizedMessage ?: "Google ドライブに作成できませんでした",
          errorCause = e,
        )
      }
    }

  override suspend fun renameFile(
    fileId: String,
    newName: String,
  ): Result<StorageItem> =
    withContext(Dispatchers.IO) {
      runCatching {
        val trimmed = newName.trim()
        val validationError = FileFormatUtils.validateEntryName(trimmed)
        if (validationError != null) throw IllegalArgumentException(validationError)
        val bodyJson = JSONObject().put("name", trimmed)
        val url = "$API_BASE/files/${encode(fileId)}?fields=${encode(FILE_FIELDS)}&supportsAllDrives=true"
        val responseBody =
          executeJsonMutation(
            method = "PATCH",
            url = url,
            jsonBody = bodyJson.toString(),
          )
        val json = JSONObject(responseBody)
        val parentId = json.optJSONArray("parents")?.optString(0).orEmpty()
        val parentPath =
          if (parentId.isNotBlank()) GoogleDrivePathUtils.filePathForId(parentId)
          else GoogleDrivePathUtils.DRIVE_ROOT_PATH
        parseFileJson(json, parentPath)
      }
    }

  override suspend fun trashFile(fileId: String): Result<Unit> =
    withContext(Dispatchers.IO) {
      runCatching {
        val bodyJson = JSONObject().put("trashed", true)
        val url = "$API_BASE/files/${encode(fileId)}?supportsAllDrives=true"
        executeJsonMutation(
          method = "PATCH",
          url = url,
          jsonBody = bodyJson.toString(),
        )
        Unit
      }
    }

  override suspend fun moveFile(
    fileId: String,
    fromParentId: String?,
    toParentId: String,
    newName: String?,
  ): Result<StorageItem> =
    withContext(Dispatchers.IO) {
      runCatching {
        val params = mutableListOf(
          "addParents=${encode(toParentId)}",
          "fields=${encode(FILE_FIELDS)}",
          "supportsAllDrives=true",
        )
        if (!fromParentId.isNullOrBlank()) {
          params.add("removeParents=${encode(fromParentId)}")
        }
        val bodyJson = JSONObject()
        if (!newName.isNullOrBlank()) {
          bodyJson.put("name", newName)
        }
        val url = "$API_BASE/files/${encode(fileId)}?${params.joinToString("&")}"
        val responseBody =
          executeJsonMutation(
            method = "PATCH",
            url = url,
            jsonBody = bodyJson.toString(),
          )
        parseFileJson(JSONObject(responseBody), GoogleDrivePathUtils.filePathForId(toParentId))
      }
    }

  override suspend fun copyFile(
    fileId: String,
    toParentId: String,
    newName: String,
  ): Result<StorageItem> =
    withContext(Dispatchers.IO) {
      runCatching {
        val bodyJson =
          JSONObject().apply {
            put("name", newName)
            put("parents", JSONArray(listOf(toParentId)))
          }
        val url =
          "$API_BASE/files/${encode(fileId)}/copy?fields=${encode(FILE_FIELDS)}&supportsAllDrives=true"
        val responseBody =
          executeJsonMutation(
            method = "POST",
            url = url,
            jsonBody = bodyJson.toString(),
          )
        parseFileJson(JSONObject(responseBody), GoogleDrivePathUtils.filePathForId(toParentId))
      }
    }

  override suspend fun uploadFile(
    parentFolderId: String,
    fileName: String,
    mimeType: String,
    sourceFile: File,
    onProgress: (Float?) -> Unit,
  ): Result<StorageItem> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (!sourceFile.exists() || !sourceFile.isFile) {
          throw IOException("アップロード対象のファイルが見つかりません")
        }
        val cleanParentId = parentFolderId.ifBlank { GoogleDrivePathUtils.DRIVE_ROOT_ID }
        val resolvedMime = mimeType.ifBlank { "application/octet-stream" }
        val metadataJson =
          JSONObject().apply {
            put("name", fileName)
            put("parents", JSONArray(listOf(cleanParentId)))
          }

        val fileSize = sourceFile.length()
        val responseJson =
          if (fileSize <= RESUMABLE_THRESHOLD_BYTES) {
            uploadMultipart(metadataJson, resolvedMime, sourceFile, onProgress)
          } else {
            uploadResumable(metadataJson, resolvedMime, sourceFile, onProgress)
          }
        onProgress(1f)
        parseFileJson(JSONObject(responseJson), GoogleDrivePathUtils.filePathForId(cleanParentId))
      }
    }

  override suspend fun updateFileContent(
    fileId: String,
    mimeType: String,
    bytes: ByteArray,
  ): Result<Unit> =
    withContext(Dispatchers.IO) {
      runCatching {
        val url = "$UPLOAD_BASE/files/${encode(fileId)}?uploadType=media&supportsAllDrives=true"
        val mediaType = (mimeType.ifBlank { "application/octet-stream" }).toMediaTypeOrNull()
        executeWithAuthRetry { token ->
          val req =
            Request.Builder()
              .url(url)
              .header("Authorization", "Bearer $token")
              .patch(bytes.toRequestBody(mediaType))
              .build()
          httpClient.newCall(req).execute().use { resp ->
            checkHttpResponse(resp)
            resp.body?.string().orEmpty()
          }
        }
        Unit
      }
    }

  override suspend fun downloadToFile(
    item: StorageItem,
    destFile: File,
    onProgress: (Float?) -> Unit,
  ): Result<File> =
    withContext(Dispatchers.IO) {
      runCatching {
        val fileId =
          item.cloudFileId ?: GoogleDrivePathUtils.extractFileId(item.path)
            ?: throw IllegalArgumentException("クラウドファイルIDを取得できませんでした")
        destFile.parentFile?.mkdirs()
        val sourceMime = item.cloudWorkspaceMimeType ?: item.mimeType
        val exportSpec = GoogleDrivePathUtils.resolveWorkspaceExport(sourceMime)
        val url =
          if (exportSpec != null) {
            "$API_BASE/files/${encode(fileId)}/export?mimeType=${encode(exportSpec.first)}"
          } else {
            "$API_BASE/files/${encode(fileId)}?alt=media&supportsAllDrives=true"
          }
        val expectedBytes = item.sizeBytes ?: -1L
        executeWithAuthRetry { token ->
          val req =
            Request.Builder()
              .url(url)
              .header("Authorization", "Bearer $token")
              .get()
              .build()
          httpClient.newCall(req).execute().use { resp ->
            checkHttpResponse(resp)
            val body = resp.body ?: throw IOException("ダウンロードデータが空です")
            val total = expectedBytes.takeIf { it > 0L } ?: body.contentLength()
            body.byteStream().use { input ->
              FileOutputStream(destFile).use { out ->
                val buf = ByteArray(64 * 1024)
                var copied = 0L
                while (true) {
                  val read = input.read(buf)
                  if (read == -1) break
                  out.write(buf, 0, read)
                  copied += read
                  if (total > 0L) {
                    onProgress((copied.toFloat() / total.toFloat()).coerceIn(0f, 0.99f))
                  }
                }
              }
            }
          }
        }
        onProgress(1f)
        destFile
      }
    }

  override suspend fun readBytes(
    item: StorageItem,
    maxBytes: Int,
  ): Result<Pair<ByteArray, Boolean>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val fileId =
          item.cloudFileId ?: GoogleDrivePathUtils.extractFileId(item.path)
            ?: throw IllegalArgumentException("クラウドファイルIDを取得できませんでした")
        val sourceMime = item.cloudWorkspaceMimeType ?: item.mimeType
        val exportSpec = GoogleDrivePathUtils.resolveWorkspaceExport(sourceMime)
        val url =
          if (exportSpec != null) {
            "$API_BASE/files/${encode(fileId)}/export?mimeType=${encode(exportSpec.first)}"
          } else {
            "$API_BASE/files/${encode(fileId)}?alt=media&supportsAllDrives=true"
          }
        executeWithAuthRetry { token ->
          val req =
            Request.Builder()
              .url(url)
              .header("Authorization", "Bearer $token")
              .get()
              .build()
          httpClient.newCall(req).execute().use { resp ->
            checkHttpResponse(resp)
            val stream = resp.body?.byteStream() ?: throw IOException("ファイル内容が空です")
            stream.use { input ->
              val buffer = ByteArray(16 * 1024)
              val out = ByteArrayOutputStream()
              var total = 0
              var truncated = false
              while (true) {
                val toRead = minOf(buffer.size, maxBytes - total)
                if (toRead <= 0) {
                  if (input.read() != -1) truncated = true
                  break
                }
                val read = input.read(buffer, 0, toRead)
                if (read == -1) break
                out.write(buffer, 0, read)
                total += read
              }
              out.toByteArray() to truncated
            }
          }
        }
      }
    }

  override suspend fun fetchThumbnailBytes(thumbnailUrl: String): ByteArray? =
    withContext(Dispatchers.IO) {
      runCatching {
        val token = tokenProvider(false)
        val req =
          Request.Builder()
            .url(thumbnailUrl)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) return@use null
          resp.body?.bytes()
        }
      }.getOrNull()
    }

  override suspend fun disconnect(): Result<Unit> =
    withContext(Dispatchers.IO) {
      runCatching {
        onClearAccountOnSignOut()
      }
    }

  private suspend fun queryFilesList(
    q: String,
    parentPath: String,
    useActualParentInItem: Boolean = false,
  ): List<StorageItem> {
    val items = mutableListOf<StorageItem>()
    var pageToken: String? = null
    var pages = 0
    do {
      currentCoroutineContext().ensureActive()
      val params =
        mutableListOf(
          "q=${encode(q)}",
          "fields=${encode("nextPageToken,files($FILE_FIELDS)")}",
          "pageSize=200",
          "orderBy=${encode("folder,name")}",
          "supportsAllDrives=true",
          "includeItemsFromAllDrives=true",
        )
      if (!pageToken.isNullOrBlank()) {
        params.add("pageToken=${encode(pageToken)}")
      }
      val url = "$API_BASE/files?${params.joinToString("&")}"
      val body = executeJsonGet(url)
      val json = JSONObject(body)
      val filesArray = json.optJSONArray("files") ?: JSONArray()
      for (i in 0 until filesArray.length()) {
        val obj = filesArray.optJSONObject(i) ?: continue
        val resolvedParent =
          if (useActualParentInItem) {
            val firstParentId = obj.optJSONArray("parents")?.optString(0).orEmpty()
            if (firstParentId.isNotBlank()) GoogleDrivePathUtils.filePathForId(firstParentId)
            else parentPath
          } else {
            parentPath
          }
        items.add(parseFileJson(obj, resolvedParent))
      }
      pageToken = json.optString("nextPageToken").takeIf { it.isNotBlank() }
      pages++
    } while (pageToken != null && pages < 5)
    return items
  }

  private fun parseFileJson(
    json: JSONObject,
    parentPath: String,
  ): StorageItem {
    val id = json.getString("id")
    val rawName = json.optString("name", id)
    val rawMime = json.optString("mimeType", "application/octet-stream")
    val isDir = rawMime == GoogleDrivePathUtils.FOLDER_MIME_TYPE
    val exportSpec = if (!isDir) GoogleDrivePathUtils.resolveWorkspaceExport(rawMime) else null
    val displayName =
      if (exportSpec != null && !rawName.endsWith(".${exportSpec.second}", ignoreCase = true)) {
        "$rawName.${exportSpec.second}"
      } else {
        rawName
      }
    val effectiveMime =
      when {
        isDir -> "inode/directory"
        exportSpec != null -> exportSpec.first
        rawMime == "application/octet-stream" -> {
          val ext = FileFormatUtils.extractExtension(displayName, false)
          if (!ext.isNullOrBlank()) SafStorageHelper.resolveMimeType(ext) else rawMime
        }
        else -> rawMime
      }
    val ext = FileFormatUtils.extractExtension(displayName, isDir)
    val sizeBytes =
      if (!isDir && json.has("size") && !json.isNull("size")) {
        json.optString("size").toLongOrNull()?.takeIf { it >= 0L }
      } else {
        null
      }
    val modifiedMillis = parseIso8601Millis(json.optString("modifiedTime"))
    val thumbUrl = json.optString("thumbnailLink").takeIf { it.isNotBlank() }
    return StorageItem(
      path = GoogleDrivePathUtils.filePathForId(id),
      parentPath = parentPath,
      displayName = displayName,
      extension = ext,
      mimeType = effectiveMime,
      sizeBytes = sizeBytes,
      lastModifiedMillis = modifiedMillis,
      isDirectory = isDir,
      isSaf = false,
      isCloud = true,
      cloudFileId = id,
      cloudThumbnailUrl = thumbUrl,
      cloudWorkspaceMimeType = if (exportSpec != null) rawMime else null,
    )
  }

  private suspend fun uploadMultipart(
    metadataJson: JSONObject,
    mimeType: String,
    sourceFile: File,
    onProgress: (Float?) -> Unit,
  ): String {
    val url = "$UPLOAD_BASE/files?uploadType=multipart&fields=${encode(FILE_FIELDS)}&supportsAllDrives=true"
    val fileLength = sourceFile.length().coerceAtLeast(1L)
    val fileBody =
      object : RequestBody() {
        override fun contentType() = mimeType.toMediaTypeOrNull()

        override fun contentLength(): Long = sourceFile.length()

        override fun writeTo(sink: BufferedSink) {
          FileInputStream(sourceFile).use { input ->
            val buf = ByteArray(64 * 1024)
            var sent = 0L
            while (true) {
              val read = input.read(buf)
              if (read == -1) break
              sink.write(buf, 0, read)
              sent += read
              onProgress((sent.toFloat() / fileLength.toFloat()).coerceIn(0f, 0.95f))
            }
          }
        }
      }
    val multipart =
      MultipartBody.Builder()
        .setType("multipart/related".toMediaType())
        .addPart(metadataJson.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
        .addPart(fileBody)
        .build()

    return executeWithAuthRetry { token ->
      val req =
        Request.Builder()
          .url(url)
          .header("Authorization", "Bearer $token")
          .post(multipart)
          .build()
      httpClient.newCall(req).execute().use { resp ->
        checkHttpResponse(resp)
        resp.body?.string().orEmpty()
      }
    }
  }

  private suspend fun uploadResumable(
    metadataJson: JSONObject,
    mimeType: String,
    sourceFile: File,
    onProgress: (Float?) -> Unit,
  ): String {
    val initUrl = "$UPLOAD_BASE/files?uploadType=resumable&fields=${encode(FILE_FIELDS)}&supportsAllDrives=true"
    val uploadSessionUri =
      executeWithAuthRetry { token ->
        val initReq =
          Request.Builder()
            .url(initUrl)
            .header("Authorization", "Bearer $token")
            .header("X-Upload-Content-Type", mimeType)
            .header("X-Upload-Content-Length", sourceFile.length().toString())
            .post(metadataJson.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .build()
        httpClient.newCall(initReq).execute().use { resp ->
          checkHttpResponse(resp)
          resp.header("Location") ?: throw IOException("アップロードセッションを開始できませんでした")
        }
      }

    val totalLength = sourceFile.length().coerceAtLeast(1L)
    val putBody =
      object : RequestBody() {
        override fun contentType() = mimeType.toMediaTypeOrNull()

        override fun contentLength(): Long = sourceFile.length()

        override fun writeTo(sink: BufferedSink) {
          FileInputStream(sourceFile).use { input ->
            val buf = ByteArray(64 * 1024)
            var sent = 0L
            while (true) {
              val read = input.read(buf)
              if (read == -1) break
              sink.write(buf, 0, read)
              sent += read
              onProgress((sent.toFloat() / totalLength.toFloat()).coerceIn(0f, 0.96f))
            }
          }
        }
      }

    val putReq =
      Request.Builder()
        .url(uploadSessionUri)
        .put(putBody)
        .build()
    return httpClient.newCall(putReq).execute().use { resp ->
      checkHttpResponse(resp)
      resp.body?.string().orEmpty()
    }
  }

  private suspend fun executeJsonGet(url: String): String =
    executeWithAuthRetry { token ->
      val req =
        Request.Builder()
          .url(url)
          .header("Authorization", "Bearer $token")
          .get()
          .build()
      httpClient.newCall(req).execute().use { resp ->
        checkHttpResponse(resp)
        resp.body?.string().orEmpty()
      }
    }

  private suspend fun executeJsonMutation(
    method: String,
    url: String,
    jsonBody: String,
  ): String =
    executeWithAuthRetry { token ->
      val body = jsonBody.toRequestBody("application/json; charset=UTF-8".toMediaType())
      val req =
        Request.Builder()
          .url(url)
          .header("Authorization", "Bearer $token")
          .method(method, body)
          .build()
      httpClient.newCall(req).execute().use { resp ->
        checkHttpResponse(resp)
        resp.body?.string().orEmpty()
      }
    }

  private suspend fun <T> executeWithAuthRetry(block: (token: String) -> T): T {
    val firstToken = tokenProvider(false)
    return try {
      block(firstToken)
    } catch (unauthorized: HttpUnauthorizedException) {
      onInvalidateToken()
      val refreshedToken = tokenProvider(true)
      block(refreshedToken)
    }
  }

  private fun checkHttpResponse(resp: okhttp3.Response) {
    if (resp.isSuccessful) return
    val code = resp.code
    if (code == 401) {
      throw HttpUnauthorizedException()
    }
    val rawError = runCatching { resp.body?.string() }.getOrNull().orEmpty()
    val apiMsg =
      runCatching {
        JSONObject(rawError).optJSONObject("error")?.optString("message")
      }.getOrNull()
    throw IOException(
      when {
        !apiMsg.isNullOrBlank() -> "Google ドライブエラー ($code): $apiMsg"
        else -> "Google ドライブとの通信に失敗しました (HTTP $code)"
      },
    )
  }

  private class HttpUnauthorizedException : IOException("HTTP 401 Unauthorized")

  private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

  private fun escapeQueryValue(raw: String): String =
    raw.replace("\\", "\\\\").replace("'", "\\'")

  private fun parseIso8601Millis(raw: String): Long? {
    if (raw.isBlank()) return null
    val patterns =
      listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSX",
        "yyyy-MM-dd'T'HH:mm:ssX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
      )
    for (pattern in patterns) {
      val parsed =
        runCatching {
          SimpleDateFormat(pattern, Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
          }.parse(raw)?.time
        }.getOrNull()
      if (parsed != null && parsed > 0L) return parsed
    }
    return null
  }
}
