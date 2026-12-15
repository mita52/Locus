package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CloudDriveAccount
import com.example.data.CollectionRepository
import com.example.data.FileCollectionSummary
import com.example.data.FileFormatUtils
import com.example.data.StorageItem
import com.example.data.StorageRoot

private const val MAX_DRAWER_SEARCH_PREVIEW_ITEMS = 12

@Composable
fun LocusNavigationDrawerSheet(
  pinnedCollections: List<FileCollectionSummary>,
  isTrashSelected: Boolean,
  onOpenCollections: () -> Unit,
  onOpenPinnedCollection: (String) -> Unit,
  onOpenStorageAnalysis: () -> Unit,
  onOpenTrash: () -> Unit,
  onOpenActivity: () -> Unit,
  onOpenSettings: () -> Unit,
  onOpenAboutApp: () -> Unit,
  globalSearchQuery: String = "",
  globalSearchResults: List<StorageItem> = emptyList(),
  isSearchingGlobal: Boolean = false,
  globalSearchError: String? = null,
  storageRoots: List<StorageRoot> = emptyList(),
  showExtensions: Boolean = true,
  hasSearchableStorage: Boolean = true,
  onGlobalSearchQueryChange: (String) -> Unit = {},
  onOpenGlobalSearchScreen: () -> Unit = {},
  onOpenGlobalSearchResult: (StorageItem) -> Unit = {},
  isCloudSelected: Boolean = false,
  cloudDriveAccount: CloudDriveAccount? = null,
  onOpenCloudLocation: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val cappedPinned = pinnedCollections.take(CollectionRepository.MAX_PINNED_COLLECTIONS)

  ModalDrawerSheet(
    modifier = modifier.widthIn(max = 316.dp).testTag("navigation_drawer_sheet"),
    drawerContainerColor = colors.surfaceContainerLow,
    windowInsets = WindowInsets.safeDrawing,
  ) {
    Column(
      modifier =
        Modifier.fillMaxHeight()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
      Text(
        text = stringResource(R.string.app_name),
        style = typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = colors.onSurface,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
      )

      HorizontalDivider(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        thickness = 0.5.dp,
        color = colors.outlineVariant,
      )

      Spacer(modifier = Modifier.height(2.dp))

      // 1. コレクション + ピン留めされたコレクション (最大50個)
      NavigationDrawerItem(
        label = {
          Text(
            text = stringResource(R.string.drawer_collections),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        icon = {
          Icon(
            imageVector = Icons.Outlined.CollectionsBookmark,
            contentDescription = null,
          )
        },
        selected = false,
        onClick = onOpenCollections,
        shape = RoundedCornerShape(14.dp),
        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = colors.surfaceContainerLow),
        modifier = Modifier.height(48.dp).testTag("drawer_item_collections"),
      )

      if (cappedPinned.isNotEmpty()) {
        Column(
          modifier =
            Modifier.fillMaxWidth()
              .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 4.dp)
              .testTag("drawer_pinned_collections_list"),
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          cappedPinned.forEach { collection ->
            PinnedCollectionDrawerRow(
              collection = collection,
              onClick = { onOpenPinnedCollection(collection.id) },
            )
          }
        }
      }

      HorizontalDivider(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        thickness = 0.5.dp,
        color = colors.outlineVariant,
      )

      // ストレージ全体検索窓（ストレージ分析の上）
      DrawerGlobalSearchSection(
        query = globalSearchQuery,
        results = globalSearchResults,
        isSearching = isSearchingGlobal,
        errorMessage = globalSearchError,
        storageRoots = storageRoots,
        showExtensions = showExtensions,
        hasSearchableStorage = hasSearchableStorage,
        onQueryChange = onGlobalSearchQueryChange,
        onSubmitSearch = onOpenGlobalSearchScreen,
        onOpenResult = onOpenGlobalSearchResult,
      )

      Spacer(modifier = Modifier.height(4.dp))

      // クラウドアクセス
      val isCloudConnected = cloudDriveAccount?.isConnected == true
      NavigationDrawerItem(
        label = {
          Text(
            text = stringResource(R.string.drawer_cloud),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        icon = {
          Icon(
            imageVector = if (isCloudConnected) Icons.Rounded.CloudDone else Icons.Outlined.Cloud,
            contentDescription = null,
          )
        },
        badge =
          if (isCloudConnected) {
            {
              Surface(
                shape = RoundedCornerShape(50),
                color = colors.primaryContainer,
              ) {
                Text(
                  text = stringResource(R.string.drawer_cloud_connected_badge),
                  style = typography.labelSmall,
                  color = colors.onPrimaryContainer,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
              }
            }
          } else {
            null
          },
        selected = isCloudSelected,
        onClick = onOpenCloudLocation,
        shape = RoundedCornerShape(14.dp),
        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = colors.surfaceContainerLow),
        modifier = Modifier.height(48.dp).testTag("drawer_item_cloud"),
      )

      // 2. ストレージ分析
      NavigationDrawerItem(
        label = {
          Text(
            text = stringResource(R.string.drawer_storage_analysis),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        icon = {
          Icon(
            imageVector = Icons.Outlined.PieChart,
            contentDescription = null,
          )
        },
        selected = false,
        onClick = onOpenStorageAnalysis,
        shape = RoundedCornerShape(14.dp),
        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = colors.surfaceContainerLow),
        modifier = Modifier.height(48.dp).testTag("drawer_item_storage_analysis"),
      )

      // 3. ゴミ箱
      NavigationDrawerItem(
        label = {
          Text(
            text = stringResource(R.string.drawer_trash),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        icon = {
          Icon(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = null,
          )
        },
        selected = isTrashSelected,
        onClick = onOpenTrash,
        shape = RoundedCornerShape(14.dp),
        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = colors.surfaceContainerLow),
        modifier = Modifier.height(48.dp).testTag("drawer_item_trash"),
      )

      // 4. アクティビティ
      NavigationDrawerItem(
        label = {
          Text(
            text = stringResource(R.string.drawer_activity),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        icon = {
          Icon(
            imageVector = Icons.Outlined.History,
            contentDescription = null,
          )
        },
        selected = false,
        onClick = onOpenActivity,
        shape = RoundedCornerShape(14.dp),
        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = colors.surfaceContainerLow),
        modifier = Modifier.height(48.dp).testTag("drawer_item_activity"),
      )

      HorizontalDivider(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        thickness = 0.5.dp,
        color = colors.outlineVariant,
      )

      // 5. 設定
      NavigationDrawerItem(
        label = {
          Text(
            text = stringResource(R.string.drawer_settings),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        icon = {
          Icon(
            imageVector = Icons.Outlined.Settings,
            contentDescription = null,
          )
        },
        selected = false,
        onClick = onOpenSettings,
        shape = RoundedCornerShape(14.dp),
        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = colors.surfaceContainerLow),
        modifier = Modifier.height(48.dp).testTag("drawer_item_settings"),
      )

      // 6. Locusについて
      NavigationDrawerItem(
        label = {
          Text(
            text = stringResource(R.string.drawer_about_locus),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        icon = {
          Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = null,
          )
        },
        selected = false,
        onClick = onOpenAboutApp,
        shape = RoundedCornerShape(14.dp),
        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = colors.surfaceContainerLow),
        modifier = Modifier.height(48.dp).testTag("drawer_item_about_locus"),
      )
    }
  }
}

@Composable
private fun PinnedCollectionDrawerRow(
  collection: FileCollectionSummary,
  onClick: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val accent = collectionAccentColor(collection.colorIndex)

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(12.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp)
        .testTag("drawer_pinned_collection_${collection.name}"),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Box(
      modifier = Modifier.size(10.dp).clip(CircleShape).background(accent),
    )

    Text(
      text = collection.name,
      style = typography.bodyMedium,
      color = colors.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )

    Icon(
      imageVector = Icons.Rounded.PushPin,
      contentDescription = stringResource(R.string.cd_pinned_badge),
      tint = colors.onSurfaceVariant,
      modifier = Modifier.size(14.dp),
    )

    Spacer(modifier = Modifier.width(2.dp))

    Text(
      text = collection.itemCount.toString(),
      style = typography.labelSmall,
      color = colors.onSurfaceVariant,
    )
  }
}

@Composable
private fun DrawerGlobalSearchSection(
  query: String,
  results: List<StorageItem>,
  isSearching: Boolean,
  errorMessage: String?,
  storageRoots: List<StorageRoot>,
  showExtensions: Boolean,
  hasSearchableStorage: Boolean,
  onQueryChange: (String) -> Unit,
  onSubmitSearch: () -> Unit,
  onOpenResult: (StorageItem) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = colors.surfaceContainerHigh,
      border = BorderStroke(0.5.dp, colors.outlineVariant),
      modifier = Modifier.fillMaxWidth().height(48.dp).testTag("drawer_global_search_box"),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Rounded.Search,
          contentDescription = null,
          tint = colors.onSurfaceVariant,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(
          modifier = Modifier.weight(1f),
          contentAlignment = Alignment.CenterStart,
        ) {
          if (query.isEmpty()) {
            Text(
              text = stringResource(R.string.drawer_global_search_placeholder),
              style = typography.bodyMedium,
              color = colors.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = typography.bodyMedium.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
            modifier = Modifier.fillMaxWidth().testTag("drawer_global_search_input"),
          )
        }
        if (query.isNotEmpty()) {
          IconButton(
            onClick = { onQueryChange("") },
            modifier = Modifier.size(48.dp).testTag("drawer_global_search_clear"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = stringResource(R.string.cd_clear_search),
              tint = colors.onSurfaceVariant,
              modifier = Modifier.size(16.dp),
            )
          }
        }
      }
    }

    AnimatedVisibility(visible = query.isNotBlank()) {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(0.5.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("drawer_global_search_results"),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            if (isSearching) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                CircularProgressIndicator(
                  modifier = Modifier.size(14.dp),
                  strokeWidth = 2.dp,
                )
                Text(
                  text = stringResource(R.string.drawer_global_search_searching),
                  style = typography.labelMedium,
                  color = colors.onSurfaceVariant,
                )
              }
            } else {
              Text(
                text = stringResource(R.string.drawer_global_search_count_format, results.size),
                style = typography.labelMedium,
                color = colors.onSurfaceVariant,
              )
              if (results.isNotEmpty()) {
                TextButton(
                  onClick = onSubmitSearch,
                  modifier = Modifier.testTag("drawer_global_search_expand_button"),
                ) {
                  Text(
                    text = stringResource(R.string.drawer_global_search_show_all),
                    style = typography.labelMedium,
                  )
                }
              }
            }
          }

          when {
            !hasSearchableStorage -> {
              Text(
                text = stringResource(R.string.drawer_global_search_permission_needed),
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              )
            }
            errorMessage != null && results.isEmpty() && !isSearching -> {
              Text(
                text = errorMessage,
                style = typography.bodySmall,
                color = colors.error,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              )
            }
            results.isEmpty() && !isSearching -> {
              Text(
                text = stringResource(R.string.drawer_global_search_empty),
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              )
            }
            else -> {
              val preview = results.take(MAX_DRAWER_SEARCH_PREVIEW_ITEMS)
              preview.forEach { item ->
                val shownName =
                  FileFormatUtils.formatDisplayName(item.displayName, item.isDirectory, showExtensions)
                val locationHint =
                  remember(item.parentPath, storageRoots) {
                    FileFormatUtils.formatLocationHint(
                      parentPath = item.parentPath,
                      roots = storageRoots,
                    )
                  }
                Row(
                  modifier =
                    Modifier.fillMaxWidth()
                      .minimumInteractiveComponentSize()
                      .clip(RoundedCornerShape(10.dp))
                      .clickable { onOpenResult(item) }
                      .padding(horizontal = 10.dp, vertical = 6.dp)
                      .testTag("drawer_global_search_result_${item.displayName}"),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  StorageItemBadge(item = item, containerSize = 36.dp, iconSize = 18.dp)
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = shownName,
                      style = typography.bodyMedium,
                      color = colors.onSurface,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    if (!locationHint.isNullOrBlank()) {
                      Text(
                        text = locationHint,
                        style = typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }
                }
              }
              if (results.size > MAX_DRAWER_SEARCH_PREVIEW_ITEMS) {
                TextButton(
                  onClick = onSubmitSearch,
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                ) {
                  Text(
                    text =
                      stringResource(
                        R.string.drawer_global_search_more_format,
                        results.size - MAX_DRAWER_SEARCH_PREVIEW_ITEMS,
                      ),
                    style = typography.labelMedium,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

