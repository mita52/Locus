package com.example.data

import android.content.Context
import android.content.Intent
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

private val Context.cloudDriveDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "locus_cloud_drive")

sealed interface DriveTokenAcquireResult {
  data class Token(val accessToken: String) : DriveTokenAcquireResult

  data class NeedsResolution(val pendingIntent: android.app.PendingIntent) : DriveTokenAcquireResult

  data class Failure(val error: Throwable) : DriveTokenAcquireResult
}

class DataStoreCloudAccountStore(private val context: Context) : CloudAccountStore {

  private object Keys {
    val CONNECTED = booleanPreferencesKey("drive_connected")
    val EMAIL = stringPreferencesKey("drive_email")
    val DISPLAY_NAME = stringPreferencesKey("drive_display_name")
    val PHOTO_URL = stringPreferencesKey("drive_photo_url")
    val QUOTA_TOTAL = longPreferencesKey("drive_quota_total")
    val QUOTA_USED = longPreferencesKey("drive_quota_used")
  }

  private val _accountFlow = MutableStateFlow<CloudDriveAccount?>(null)
  val accountFlow: StateFlow<CloudDriveAccount?> = _accountFlow.asStateFlow()

  val persistedAccountFlow: Flow<CloudDriveAccount?> =
    context.cloudDriveDataStore.data.map { prefs ->
      val connected = prefs[Keys.CONNECTED] ?: false
      if (!connected) {
        null
      } else {
        CloudDriveAccount(
          email = prefs[Keys.EMAIL],
          displayName = prefs[Keys.DISPLAY_NAME],
          photoUrl = prefs[Keys.PHOTO_URL],
          quotaTotalBytes = prefs[Keys.QUOTA_TOTAL],
          quotaUsedBytes = prefs[Keys.QUOTA_USED],
          isConnected = true,
        )
      }
    }

  suspend fun loadInitial(): CloudDriveAccount? {
    val account = persistedAccountFlow.first()
    _accountFlow.value = account
    return account
  }

  override fun currentAccount(): CloudDriveAccount? = _accountFlow.value

  override suspend fun saveAccount(account: CloudDriveAccount) {
    _accountFlow.value = account
    context.cloudDriveDataStore.edit { prefs ->
      prefs[Keys.CONNECTED] = account.isConnected
      if (account.email != null) prefs[Keys.EMAIL] = account.email else prefs.remove(Keys.EMAIL)
      if (account.displayName != null) prefs[Keys.DISPLAY_NAME] = account.displayName
      else prefs.remove(Keys.DISPLAY_NAME)
      if (account.photoUrl != null) prefs[Keys.PHOTO_URL] = account.photoUrl
      else prefs.remove(Keys.PHOTO_URL)
      if (account.quotaTotalBytes != null) prefs[Keys.QUOTA_TOTAL] = account.quotaTotalBytes
      else prefs.remove(Keys.QUOTA_TOTAL)
      if (account.quotaUsedBytes != null) prefs[Keys.QUOTA_USED] = account.quotaUsedBytes
      else prefs.remove(Keys.QUOTA_USED)
    }
  }

  override suspend fun clearAccount() {
    _accountFlow.value = null
    context.cloudDriveDataStore.edit { prefs -> prefs.clear() }
  }
}

class GoogleDriveAuthManager(
  private val context: Context,
  private val accountStore: DataStoreCloudAccountStore,
) {
  companion object {
    val DRIVE_SCOPES =
      listOf(
        Scope("https://www.googleapis.com/auth/drive"),
        Scope("https://www.googleapis.com/auth/userinfo.email"),
        Scope("https://www.googleapis.com/auth/userinfo.profile"),
      )
    private const val TOKEN_CACHE_TTL_MS = 45L * 60L * 1000L
  }

  @Volatile private var cachedToken: String? = null
  @Volatile private var tokenFetchedAtMillis: Long = 0L

  val accountFlow: StateFlow<CloudDriveAccount?> = accountStore.accountFlow

  suspend fun restorePersistedAccount(): CloudDriveAccount? = accountStore.loadInitial()

  fun invalidateToken() {
    cachedToken = null
    tokenFetchedAtMillis = 0L
  }

  suspend fun requestDriveAuthorization(): DriveTokenAcquireResult =
    withContext(Dispatchers.IO) {
      try {
        val request =
          AuthorizationRequest.builder()
            .setRequestedScopes(DRIVE_SCOPES)
            .build()
        val result =
          suspendCancellableCoroutine { cont ->
            Identity.getAuthorizationClient(context)
              .authorize(request)
              .addOnSuccessListener { authResult ->
                if (cont.isActive) cont.resume(authResult)
              }
              .addOnFailureListener { err ->
                if (cont.isActive) cont.resumeWithException(err)
              }
          }
        if (result.hasResolution()) {
          val pendingIntent = result.pendingIntent
          if (pendingIntent != null) {
            DriveTokenAcquireResult.NeedsResolution(pendingIntent)
          } else {
            DriveTokenAcquireResult.Failure(IllegalStateException("承認画面を開けませんでした"))
          }
        } else {
          val token = result.accessToken
          if (token.isNullOrBlank()) {
            DriveTokenAcquireResult.Failure(IllegalStateException("アクセストークンを取得できませんでした"))
          } else {
            cacheToken(token)
            if (accountStore.currentAccount()?.isConnected != true) {
              accountStore.saveAccount(CloudDriveAccount(isConnected = true))
            }
            DriveTokenAcquireResult.Token(token)
          }
        }
      } catch (e: Exception) {
        DriveTokenAcquireResult.Failure(e)
      }
    }

  suspend fun handleAuthorizationIntentResult(data: Intent?): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val authResult =
          Identity.getAuthorizationClient(context)
            .getAuthorizationResultFromIntent(data)
        val token =
          authResult.accessToken?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("アクセストークンを取得できませんでした")
        cacheToken(token)
        if (accountStore.currentAccount()?.isConnected != true) {
          accountStore.saveAccount(CloudDriveAccount(isConnected = true))
        }
        token
      }
    }

  suspend fun getAccessToken(forceRefresh: Boolean = false): String {
    val now = System.currentTimeMillis()
    val current = cachedToken
    if (!forceRefresh && !current.isNullOrBlank() && (now - tokenFetchedAtMillis) < TOKEN_CACHE_TTL_MS) {
      return current
    }
    return when (val acquired = requestDriveAuthorization()) {
      is DriveTokenAcquireResult.Token -> acquired.accessToken
      is DriveTokenAcquireResult.NeedsResolution -> {
        throw GoogleDriveAuthResolutionException(acquired.pendingIntent)
      }
      is DriveTokenAcquireResult.Failure -> {
        throw GoogleDriveReauthRequiredException(
          acquired.error.localizedMessage ?: "Google ドライブの再認証が必要です",
        )
      }
    }
  }

  suspend fun signOut() {
    invalidateToken()
    accountStore.clearAccount()
    runCatching {
      CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
    }
  }

  private fun cacheToken(token: String) {
    cachedToken = token
    tokenFetchedAtMillis = System.currentTimeMillis()
  }
}
