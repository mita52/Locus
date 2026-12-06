package com.example.ui.components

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CollectionRepository
import com.example.data.FileCollectionSummary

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
          .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
      Text(
        text = stringResource(R.string.app_name),
        style = typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = colors.onSurface,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
      )

      HorizontalDivider(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        thickness = 0.5.dp,
        color = colors.outlineVariant,
      )

      Spacer(modifier = Modifier.height(4.dp))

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
        modifier = Modifier.testTag("drawer_item_collections"),
      )

      if (cappedPinned.isNotEmpty()) {
        Column(
          modifier =
            Modifier.fillMaxWidth()
              .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 6.dp)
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
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        thickness = 0.5.dp,
        color = colors.outlineVariant,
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
        modifier = Modifier.testTag("drawer_item_storage_analysis"),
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
        modifier = Modifier.testTag("drawer_item_trash"),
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
        modifier = Modifier.testTag("drawer_item_activity"),
      )

      HorizontalDivider(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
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
        modifier = Modifier.testTag("drawer_item_settings"),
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
        modifier = Modifier.testTag("drawer_item_about_locus"),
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
